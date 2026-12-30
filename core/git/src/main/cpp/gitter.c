#define _DEFAULT_SOURCE /* lstat */
#include <jni.h>
#include <git2.h>
#include <git2/sys/errors.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdatomic.h>
#include <string.h>
#include <sys/stat.h>

/* Replies are NUL-separated byte fields, so any filename survives JNI. */
typedef struct { char *data; size_t len; int failed; } buf;

static void put(buf *b, const char *s) {
    size_t n = strlen(s) + 1;
    char *p = b->failed ? NULL : realloc(b->data, b->len + n);
    if (!p) { b->failed = 1; return; }
    memcpy(p + b->len, s, n);
    b->data = p;
    b->len += n;
}

static jbyteArray reply(JNIEnv *env, buf *b) {
    jbyteArray out = b->failed ? NULL : (*env)->NewByteArray(env, (jsize)b->len);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, (jsize)b->len, (const jbyte *)b->data);
    free(b->data);
    return out;
}

static jbyteArray fail(JNIEnv *env) {
    const git_error *e = git_error_last();
    buf b = {0};
    put(&b, "error");
    put(&b, e && e->message ? e->message : "Unknown Git error");
    return reply(env, &b);
}

static char *cstr(JNIEnv *env, jbyteArray a) {
    jsize n = (*env)->GetArrayLength(env, a);
    char *s = calloc((size_t)n + 1, 1);
    if (s) (*env)->GetByteArrayRegion(env, a, 0, n, (jbyte *)s);
    return s;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    if (git_libgit2_init() < 0) return JNI_ERR;
    /* A silent server must not hang an operation forever. */
    git_libgit2_opts(GIT_OPT_SET_SERVER_CONNECT_TIMEOUT, 30000);
    git_libgit2_opts(GIT_OPT_SET_SERVER_TIMEOUT, 60000);
#ifdef __ANDROID__
    /* Shared storage reports another owner for every file, which libgit2 would refuse. */
    git_libgit2_opts(GIT_OPT_SET_OWNER_VALIDATION, 0);
    git_libgit2_opts(GIT_OPT_SET_SSL_CERT_LOCATIONS, NULL, "/system/etc/security/cacerts");
#endif
    return JNI_VERSION_1_6;
}

#define FN(name) Java_io_github_abrahamny_gitter_core_git_NativeGit_##name

JNIEXPORT jbyteArray JNICALL FN(nativeInit)(JNIEnv *env, jobject self, jbyteArray jpath) {
    char *path = cstr(env, jpath);
    git_repository *repo = NULL;
    git_repository_init_options opts = GIT_REPOSITORY_INIT_OPTIONS_INIT;
    opts.flags = GIT_REPOSITORY_INIT_MKPATH | GIT_REPOSITORY_INIT_NO_REINIT;
    opts.initial_head = "main";
    int rc = git_repository_init_ext(&repo, path, &opts);
    free(path);
    if (rc < 0) return fail(env);
    git_repository_free(repo);
    buf b = {0};
    put(&b, "ok");
    return reply(env, &b);
}

/* ok, branch, then pairs of (status flags, path) */
JNIEXPORT jbyteArray JNICALL FN(nativeStatus)(JNIEnv *env, jobject self, jbyteArray jpath) {
    char *path = cstr(env, jpath);
    git_repository *repo = NULL;
    git_status_list *list = NULL;
    git_reference *head = NULL;
    git_status_options opts = GIT_STATUS_OPTIONS_INIT;
    opts.flags = GIT_STATUS_OPT_INCLUDE_UNTRACKED | GIT_STATUS_OPT_RECURSE_UNTRACKED_DIRS |
        GIT_STATUS_OPT_INCLUDE_IGNORED;
    int rc = git_repository_open(&repo, path);
    free(path);
    if (rc < 0 || git_status_list_new(&list, repo, &opts) < 0) {
        git_repository_free(repo);
        return fail(env);
    }
    buf b = {0};
    put(&b, "ok");
    if (git_repository_head_detached(repo) == 1) {
        put(&b, "Detached HEAD");
    } else if (git_reference_lookup(&head, repo, "HEAD") == 0 && git_reference_symbolic_target(head)) {
        const char *target = git_reference_symbolic_target(head);
        put(&b, strncmp(target, "refs/heads/", 11) == 0 ? target + 11 : target);
    } else {
        put(&b, "Unknown HEAD");
    }
    for (size_t i = 0; i < git_status_list_entrycount(list); i++) {
        const git_status_entry *s = git_status_byindex(list, i);
        const git_diff_delta *d = s->index_to_workdir ? s->index_to_workdir : s->head_to_index;
        char flags[16];
        snprintf(flags, sizeof flags, "%u", (unsigned)s->status);
        put(&b, flags);
        put(&b, d->new_file.path);
    }
    git_reference_free(head);
    git_status_list_free(list);
    git_repository_free(repo);
    return reply(env, &b);
}

/* The mask holds one '1' (stage) or '0' (skip) per hunk, in diff order. */
typedef struct { const char *mask; size_t next; } pick;

static int pick_hunk(const git_diff_hunk *hunk, void *payload) {
    pick *p = payload;
    return p->next < strlen(p->mask) && p->mask[p->next++] == '1' ? 0 : 1;
}

static int stage_hunks(git_repository *repo, git_tree *base, char *file, const char *mask) {
    git_diff *diff = NULL;
    git_diff_options opts = GIT_DIFF_OPTIONS_INIT;
    git_apply_options apply = GIT_APPLY_OPTIONS_INIT;
    char *paths[] = { file };
    pick p = { mask, 0 };
    opts.flags = GIT_DIFF_DISABLE_PATHSPEC_MATCH;
    opts.pathspec.strings = paths;
    opts.pathspec.count = 1;
    apply.hunk_cb = pick_hunk;
    apply.payload = &p;
    int rc = git_diff_tree_to_workdir(&diff, repo, base, &opts);
    if (rc == 0) rc = git_apply(repo, diff, GIT_APPLY_LOCATION_INDEX, &apply);
    git_diff_free(diff);
    return rc;
}

/* Commits exactly the listed NUL-separated paths on top of HEAD, or amends HEAD with them. */
JNIEXPORT jbyteArray JNICALL FN(nativeCommit)(JNIEnv *env, jobject self, jbyteArray jpath,
        jbyteArray jmsg, jbyteArray jname, jbyteArray jmail, jbyteArray jfiles, jboolean amend) {
    char *path = cstr(env, jpath), *msg = cstr(env, jmsg), *files = cstr(env, jfiles);
    char *name = cstr(env, jname), *mail = cstr(env, jmail);
    size_t length = (size_t)(*env)->GetArrayLength(env, jfiles);
    git_repository *repo = NULL;
    git_index *index = NULL;
    git_tree *tree = NULL, *base = NULL;
    git_commit *head = NULL;
    git_signature *sig = NULL;
    git_oid tree_id, id;
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    if (rc == 0 && git_repository_state(repo) != GIT_REPOSITORY_STATE_NONE) {
        git_error_set_str(GIT_ERROR_REPOSITORY, "A merge or rebase is in progress. Finish it before committing here.");
        rc = -1;
    }
    if (rc == 0) rc = git_repository_index(&index, repo);
    if (rc == 0 && git_repository_head_unborn(repo) != 1) {
        rc = git_revparse_single((git_object **)&head, repo, "HEAD");
        if (rc == 0) rc = git_commit_tree(&base, head);
        if (rc == 0) rc = git_index_read_tree(index, base);
    } else if (rc == 0) rc = git_index_clear(index);
    for (size_t i = 0; rc == 0 && i < length; i += strlen(files + i) + 1) {
        char full[4096];
        struct stat st;
        if (strchr(files + i, 1)) continue; /* partial files are applied below */
        snprintf(full, sizeof full, "%s%s", git_repository_workdir(repo), files + i);
        rc = lstat(full, &st) == 0 ? git_index_add_bypath(index, files + i)
                                   : git_index_remove_bypath(index, files + i);
    }
    if (rc == 0) rc = git_index_write(index);
    for (size_t i = 0, next; rc == 0 && i < length; i = next) {
        next = i + strlen(files + i) + 1;
        char *mask = strchr(files + i, 1);
        if (!mask) continue;
        *mask = 0;
        rc = stage_hunks(repo, base, files + i, mask + 1);
    }
    if (rc == 0) rc = git_index_read(index, 1);
    if (rc == 0) rc = git_index_write_tree(&tree_id, index);
    if (rc == 0) rc = git_tree_lookup(&tree, repo, &tree_id);
    if (rc == 0) rc = git_signature_now(&sig, name, mail);
    if (rc == 0 && !amend && (head ? git_oid_equal(&tree_id, git_tree_id(base)) : !git_index_entrycount(index))) {
        git_error_set_str(GIT_ERROR_INDEX, "There is nothing to commit.");
        rc = -1;
    }
    if (rc == 0 && amend) {
        if (head) rc = git_commit_amend(&id, head, "HEAD", NULL, sig, NULL, msg, tree);
        else { git_error_set_str(GIT_ERROR_INDEX, "There is no commit to amend."); rc = -1; }
    } else if (rc == 0) {
        const git_commit *parents[] = { head };
        rc = git_commit_create(&id, repo, "HEAD", sig, sig, NULL, msg, tree, head ? 1 : 0, parents);
    }
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else { put(&b, "ok"); out = reply(env, &b); }
    git_signature_free(sig);
    git_commit_free(head);
    git_tree_free(tree);
    git_tree_free(base);
    git_index_free(index);
    git_repository_free(repo);
    free(path); free(msg); free(files); free(name); free(mail);
    return out;
}

/* Returns one file to its HEAD state; a file HEAD doesn't have is deleted. */
JNIEXPORT jbyteArray JNICALL FN(nativeDiscard)(JNIEnv *env, jobject self, jbyteArray jpath, jbyteArray jfile) {
    char *path = cstr(env, jpath), *file = cstr(env, jfile);
    char *paths[] = { file };
    git_strarray spec = { paths, 1 };
    git_repository *repo = NULL;
    git_index *index = NULL;
    git_object *head = NULL;
    git_tree *tree = NULL;
    git_tree_entry *entry = NULL;
    git_checkout_options opts = GIT_CHECKOUT_OPTIONS_INIT;
    opts.checkout_strategy = GIT_CHECKOUT_FORCE | GIT_CHECKOUT_DISABLE_PATHSPEC_MATCH;
    opts.paths = spec;
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    if (rc == 0 && git_repository_head_unborn(repo) != 1) {
        rc = git_revparse_single(&head, repo, "HEAD");
        if (rc == 0) rc = git_object_peel((git_object **)&tree, head, GIT_OBJECT_TREE);
        if (rc == 0) rc = git_reset_default(repo, head, &spec);
        if (rc == 0) git_tree_entry_bypath(&entry, tree, file);
    } else if (rc == 0) {
        rc = git_repository_index(&index, repo);
        if (rc == 0) rc = git_index_remove_bypath(index, file);
        if (rc == 0) rc = git_index_write(index);
    }
    if (rc == 0 && entry) rc = git_checkout_head(repo, &opts);
    else if (rc == 0) {
        char full[4096];
        snprintf(full, sizeof full, "%s%s", git_repository_workdir(repo), file);
        if (remove(full) != 0) { git_error_set_str(GIT_ERROR_OS, "Couldn't delete the file."); rc = -1; }
    }
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else { put(&b, "ok"); out = reply(env, &b); }
    git_tree_entry_free(entry);
    git_tree_free(tree);
    git_object_free(head);
    git_index_free(index);
    git_repository_free(repo);
    free(path); free(file);
    return out;
}

/* Finds a recent commit making the same change as the diff (by patch ID). */
static void find_applied(git_repository *repo, git_diff *diff, char *out, size_t size) {
    git_oid wanted, id, got;
    git_revwalk *walk = NULL;
    if (git_diff_patchid(&wanted, diff, NULL) < 0 || git_revwalk_new(&walk, repo) < 0) return;
    if (git_revwalk_push_head(walk) == 0) {
        for (int n = 0; n < 200 && !*out && git_revwalk_next(&id, walk) == 0; n++) {
            git_commit *c = NULL, *p = NULL;
            git_tree *old = NULL, *new = NULL;
            git_diff *d = NULL;
            if (git_commit_lookup(&c, repo, &id) == 0 && git_commit_parentcount(c) == 1 &&
                git_commit_parent(&p, c, 0) == 0 && git_commit_tree(&old, p) == 0 &&
                git_commit_tree(&new, c) == 0 && git_diff_tree_to_tree(&d, repo, old, new, NULL) == 0 &&
                git_diff_patchid(&got, d, NULL) == 0 && git_oid_equal(&got, &wanted))
                git_oid_tostr(out, size, &id);
            git_diff_free(d);
            git_tree_free(old);
            git_tree_free(new);
            git_commit_free(p);
            git_commit_free(c);
        }
    }
    git_revwalk_free(walk);
}

/* ok, then (id, parent ids, author, summary, ref names) across all refs, up to 200 */
JNIEXPORT jbyteArray JNICALL FN(nativeLog)(JNIEnv *env, jobject self, jbyteArray jpath) {
    char *path = cstr(env, jpath);
    git_repository *repo = NULL;
    git_revwalk *walk = NULL;
    git_strarray names = {0};
    git_oid id, *tips = NULL;
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    free(path);
    if (rc == 0) rc = git_revwalk_new(&walk, repo);
    if (rc == 0 && git_repository_head_unborn(repo) != 1) rc = git_revwalk_push_head(walk);
    if (rc == 0) rc = git_revwalk_push_glob(walk, "*");
    if (rc == 0) rc = git_reference_list(&names, repo);
    if (rc < 0) {
        git_revwalk_free(walk);
        git_repository_free(repo);
        return fail(env);
    }
    tips = calloc(names.count ? names.count : 1, sizeof *tips);
    for (size_t i = 0; tips && i < names.count; i++) {
        git_object *o = NULL, *c = NULL;
        if (git_revparse_single(&o, repo, names.strings[i]) == 0 &&
            git_object_peel(&c, o, GIT_OBJECT_COMMIT) == 0) git_oid_cpy(&tips[i], git_object_id(c));
        git_object_free(c);
        git_object_free(o);
    }
    put(&b, "ok");
    git_revwalk_sorting(walk, GIT_SORT_TOPOLOGICAL | GIT_SORT_TIME);
    for (int n = 0; tips && n < 200 && git_revwalk_next(&id, walk) == 0; n++) {
        git_commit *c = NULL;
        if (git_commit_lookup(&c, repo, &id) < 0) break;
        char hex[GIT_OID_SHA1_HEXSIZE + 1], parents[1024] = "", labels[1024] = "";
        git_oid_tostr(hex, sizeof hex, &id);
        put(&b, hex);
        for (unsigned i = 0; i < git_commit_parentcount(c) && i < 16; i++) {
            git_oid_tostr(hex, sizeof hex, git_commit_parent_id(c, i));
            strcat(parents, hex);
            strcat(parents, " ");
        }
        put(&b, parents);
        put(&b, git_commit_author(c)->name);
        const char *summary = git_commit_summary(c);
        put(&b, summary ? summary : "");
        for (size_t i = 0; i < names.count; i++) {
            const char *r = names.strings[i];
            if (!git_oid_equal(&tips[i], &id)) continue;
            if (!strncmp(r, "refs/heads/", 11)) r += 11;
            else if (!strncmp(r, "refs/remotes/", 13)) r += 13;
            else if (!strncmp(r, "refs/tags/", 10)) r += 10;
            size_t used = strlen(labels);
            snprintf(labels + used, sizeof labels - used, "[%s] ", r);
        }
        put(&b, labels);
        /* Commit time, then lines added and removed against the first parent. */
        char number[32];
        snprintf(number, sizeof number, "%lld", (long long)git_commit_time(c));
        put(&b, number);
        git_commit *parent = NULL;
        git_tree *now = NULL, *before = NULL;
        git_diff *diff = NULL;
        git_diff_stats *stats = NULL;
        size_t added = 0, removed = 0;
        if (git_commit_tree(&now, c) == 0 &&
            (!git_commit_parentcount(c) ||
             (git_commit_parent(&parent, c, 0) == 0 && git_commit_tree(&before, parent) == 0)) &&
            git_diff_tree_to_tree(&diff, repo, before, now, NULL) == 0 && git_diff_get_stats(&stats, diff) == 0) {
            added = git_diff_stats_insertions(stats);
            removed = git_diff_stats_deletions(stats);
        }
        snprintf(number, sizeof number, "%zu", added);
        put(&b, number);
        snprintf(number, sizeof number, "%zu", removed);
        put(&b, number);
        git_diff_stats_free(stats);
        git_diff_free(diff);
        git_tree_free(now);
        git_tree_free(before);
        git_commit_free(parent);
        git_commit_free(c);
    }
    free(tips);
    git_strarray_dispose(&names);
    git_revwalk_free(walk);
    git_repository_free(repo);
    return reply(env, &b);
}

/* For SSH, user is the private key's path and token the trusted host key's SHA-256 in hex. */
typedef struct { const char *user, *token; int tries; char rejected[256]; char only[512]; } auth;

/* One network operation runs at a time; Kotlin polls these and can ask it to stop. */
static atomic_int cancelled, phase;
static atomic_long done_count, total_count;

static int report(int step, long done, long total) {
    atomic_store(&phase, step);
    atomic_store(&done_count, done);
    atomic_store(&total_count, total);
    return atomic_load(&cancelled) ? GIT_EUSER : 0;
}

static int receiving(const git_indexer_progress *p, void *payload) {
    if (p->total_objects && p->received_objects == p->total_objects)
        return report(2, p->indexed_deltas, p->total_deltas);
    return report(1, p->received_objects, p->total_objects);
}
static int packing(int stage, uint32_t current, uint32_t total, void *payload) { return report(3, current, total); }
static int sending(unsigned current, unsigned total, size_t bytes, void *payload) { return report(4, current, total); }
static void checking_out(const char *file, size_t done, size_t total, void *payload) { report(5, (long)done, (long)total); }

static int check_host(git_cert *cert, int valid, const char *host, void *payload) {
    auth *a = payload;
    if (cert->cert_type != GIT_CERT_HOSTKEY_LIBSSH2) return GIT_PASSTHROUGH; /* TLS keeps its own check */
    char hex[65];
    for (int i = 0; i < 32; i++) snprintf(hex + 2 * i, 3, "%02x", ((git_cert_hostkey *)cert)->hash_sha256[i]);
    if (!strcmp(hex, a->token)) return 0;
    snprintf(a->rejected, sizeof a->rejected, "HOSTKEY %s", hex);
    git_error_set_str(GIT_ERROR_SSH, "The server's identity isn't trusted.");
    return GIT_ECERTIFICATE;
}

static int credentials(git_credential **out, const char *url, const char *from_url,
        unsigned int allowed, void *payload) {
    auth *a = payload;
    if (*a->only && strncmp(url, a->only, strlen(a->only))) {
        git_error_set_str(GIT_ERROR_NET, "A submodule on another server needs a login. It wasn't sent one.");
        return GIT_EAUTH;
    }
    if (allowed == GIT_CREDENTIAL_USERNAME) return git_credential_username_new(out, "git");
    if (allowed & GIT_CREDENTIAL_SSH_KEY) {
        if (a->tries++ >= 1) {
            git_error_set_str(GIT_ERROR_SSH, "The server rejected the SSH key. Add Gitter's public key to your account.");
            return GIT_EAUTH;
        }
        char pub[4096];
        snprintf(pub, sizeof pub, "%s.pub", a->user);
        return git_credential_ssh_key_new(out, from_url ? from_url : "git", pub, a->user, "");
    }
    if (!*a->token || a->tries++ >= 3) {
        git_error_set_str(GIT_ERROR_NET, "Authentication failed. Check the username and token.");
        return GIT_EAUTH;
    }
    return git_credential_userpass_plaintext_new(out, *a->user ? a->user : "git", a->token);
}

typedef struct { git_repository *repo; git_submodule_update_options *opts; } modules;

static int update_module(git_submodule *sm, const char *name, void *payload) {
    return git_submodule_update(sm, 1, ((modules *)payload)->opts);
}

/* "https://host/" or "user@host:" of the origin URL. */
static void server_of(const char *url, char *out, size_t size) {
    const char *scheme = strstr(url, "://");
    const char *end = scheme ? strchr(scheme + 3, '/') : strchr(url, ':');
    snprintf(out, size, "%.*s", end ? (int)(end - url + 1) : (int)strlen(url), url);
}

static int pushed(const char *ref, const char *status, void *payload) {
    auth *a = payload;
    if (status) snprintf(a->rejected, sizeof a->rejected, "Push rejected: %s", status);
    return 0;
}

static int fast_forward(git_repository *repo, git_remote *remote, const char *branch) {
    char tracking[1024];
    git_reference *upstream = NULL, *moved = NULL;
    git_annotated_commit *theirs = NULL;
    git_object *commit = NULL;
    git_merge_analysis_t analysis;
    git_merge_preference_t preference;
    git_checkout_options checkout = GIT_CHECKOUT_OPTIONS_INIT;
    checkout.checkout_strategy = GIT_CHECKOUT_SAFE;
    snprintf(tracking, sizeof tracking, "refs/remotes/%s/%s", git_remote_name(remote), branch + 11);
    int rc = git_reference_lookup(&upstream, repo, tracking);
    if (rc < 0) goto done;
    if ((rc = git_annotated_commit_from_ref(&theirs, repo, upstream)) < 0) goto done;
    const git_annotated_commit *heads[] = { theirs };
    if ((rc = git_merge_analysis(&analysis, &preference, repo, heads, 1)) < 0) goto done;
    if (analysis & GIT_MERGE_ANALYSIS_UP_TO_DATE) goto done;
    if (!(analysis & GIT_MERGE_ANALYSIS_FASTFORWARD)) {
        git_error_set_str(GIT_ERROR_MERGE, "History has diverged. Open the branch menu and merge the remote branch into the current one.");
        rc = -1;
        goto done;
    }
    const git_oid *id = git_annotated_commit_id(theirs);
    if ((rc = git_object_lookup(&commit, repo, id, GIT_OBJECT_COMMIT)) < 0 ||
        (rc = git_checkout_tree(repo, commit, &checkout)) < 0) goto done;
    rc = git_reference_create(&moved, repo, branch, id, 1, "pull: fast-forward");
done:
    git_reference_free(moved);
    git_object_free(commit);
    git_annotated_commit_free(theirs);
    git_reference_free(upstream);
    return rc;
}

/* origin, or the only remote when there is no origin. */
static int default_remote(git_remote **out, git_repository *repo) {
    int rc = git_remote_lookup(out, repo, "origin");
    if (rc != GIT_ENOTFOUND) return rc;
    git_strarray names = {0};
    if (git_remote_list(&names, repo) == 0 && names.count == 1) rc = git_remote_lookup(out, repo, names.strings[0]);
    git_strarray_dispose(&names);
    return rc;
}

/* op: 0 clone, 1 pull, 2 push, 3 read the origin URL, 4 push the tag named in url */
JNIEXPORT jbyteArray JNICALL FN(nativeSync)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jurl, jbyteArray juser, jbyteArray jtoken) {
    char *path = cstr(env, jpath), *url = cstr(env, jurl);
    char *user = cstr(env, juser), *token = cstr(env, jtoken);
    git_repository *repo = NULL;
    git_remote *remote = NULL;
    git_reference *head = NULL;
    auth a = { user, token, 0, "" };
    buf b = {0};
    int rc;
    git_fetch_options fetch = GIT_FETCH_OPTIONS_INIT;
    fetch.callbacks.credentials = credentials;
    fetch.callbacks.certificate_check = check_host;
    fetch.callbacks.transfer_progress = receiving;
    fetch.callbacks.pack_progress = packing;
    fetch.callbacks.push_transfer_progress = sending;
    if (op != 3) { atomic_store(&cancelled, 0); report(0, 0, 0); }
    /* Android has no HOME for libgit2's known_hosts lookup; use the key's private folder. */
    if (!strncmp(user, "/", 1)) {
        char home[4096];
        snprintf(home, sizeof home, "%s", user);
        *strrchr(home, '/') = 0;
        git_libgit2_opts(GIT_OPT_SET_HOMEDIR, home);
    }
    fetch.callbacks.payload = &a;
    fetch.proxy_opts.type = GIT_PROXY_AUTO;
    if (op == 0) {
        git_clone_options opts = GIT_CLONE_OPTIONS_INIT;
        opts.fetch_opts = fetch;
        opts.checkout_opts.progress_cb = checking_out;
        rc = git_clone(&repo, url, path, &opts);
    } else {
        rc = git_repository_open(&repo, path);
        if (rc == 0) rc = default_remote(&remote, repo);
        if (rc == GIT_ENOTFOUND && op == 2 && *url) rc = git_remote_create(&remote, repo, "origin", url);
        if (rc == GIT_ENOTFOUND && op == 3) { rc = 0; goto done; }
        if (rc == 0 && (op == 1 || op == 2)) rc = git_reference_lookup(&head, repo, "HEAD");
        const char *branch = head ? git_reference_symbolic_target(head) : NULL;
        if (rc == 0 && (op == 1 || op == 2) && !branch) {
            git_error_set_str(GIT_ERROR_REFERENCE, "Check out a branch first.");
            rc = -1;
        }
        if (rc == 0 && op == 5) {
            server_of(git_remote_url(remote), a.only, sizeof a.only);
            git_submodule_update_options opts = GIT_SUBMODULE_UPDATE_OPTIONS_INIT;
            opts.fetch_opts = fetch;
            modules m = { repo, &opts };
            rc = git_submodule_foreach(repo, update_module, &m);
        } else if (rc == 0 && op == 1) {
            rc = git_remote_fetch(remote, NULL, &fetch, NULL);
            if (rc == 0) rc = fast_forward(repo, remote, branch);
        } else if (rc == 0 && (op == 2 || op == 4)) {
            char spec[2048];
            if (op == 4) snprintf(spec, sizeof spec, "refs/tags/%s:refs/tags/%s", url, url);
            else snprintf(spec, sizeof spec, "%s:%s", branch, branch);
            char *specs[] = { spec };
            git_strarray refs = { specs, 1 };
            git_push_options opts = GIT_PUSH_OPTIONS_INIT;
            opts.callbacks = fetch.callbacks;
            opts.callbacks.push_update_reference = pushed;
            opts.proxy_opts.type = GIT_PROXY_AUTO;
            rc = git_remote_push(remote, &refs, &opts);
        }
    }
done:;
    jbyteArray out;
    if (rc < 0 && !strncmp(a.rejected, "HOSTKEY ", 8)) {
        put(&b, "error");
        put(&b, a.rejected);
        out = reply(env, &b);
    } else if (rc < 0 && op != 3 && atomic_load(&cancelled)) {
        put(&b, "error");
        put(&b, "Cancelled.");
        out = reply(env, &b);
    } else if (rc < 0) {
        out = fail(env);
    } else {
        put(&b, *a.rejected ? "error" : "ok");
        if (*a.rejected) put(&b, a.rejected);
        else if (op == 3 && remote) put(&b, git_remote_url(remote));
        out = reply(env, &b);
    }
    git_reference_free(head);
    git_remote_free(remote);
    git_repository_free(repo);
    free(path); free(url); free(user); free(token);
    return out;
}

static int switch_to(git_repository *repo, const char *refname) {
    git_object *commit = NULL;
    git_checkout_options opts = GIT_CHECKOUT_OPTIONS_INIT;
    opts.checkout_strategy = GIT_CHECKOUT_SAFE;
    int rc = git_revparse_single(&commit, repo, refname);
    if (rc == 0) rc = git_checkout_tree(repo, commit, &opts);
    if (rc == 0) rc = git_repository_set_head(repo, refname);
    git_object_free(commit);
    return rc;
}

/* Merges without touching the working tree unless the result is conflict-free. */
static int merge(git_repository *repo, git_reference *theirs, const char *name, const char *mail) {
    git_reference *head = NULL, *moved = NULL;
    git_commit *ours = NULL, *other = NULL;
    git_index *index = NULL;
    git_tree *tree = NULL;
    git_signature *sig = NULL;
    git_oid tree_id, id;
    git_checkout_options opts = GIT_CHECKOUT_OPTIONS_INIT;
    opts.checkout_strategy = GIT_CHECKOUT_SAFE;
    int rc;
    if ((rc = git_repository_head(&head, repo)) < 0 ||
        (rc = git_reference_peel((git_object **)&ours, head, GIT_OBJECT_COMMIT)) < 0 ||
        (rc = git_reference_peel((git_object **)&other, theirs, GIT_OBJECT_COMMIT)) < 0) goto done;
    const git_oid *a = git_commit_id(ours), *b = git_commit_id(other);
    if (git_oid_equal(a, b) || git_graph_descendant_of(repo, a, b) == 1) goto done;
    if (git_graph_descendant_of(repo, b, a) == 1) {
        if ((rc = git_checkout_tree(repo, (git_object *)other, &opts)) == 0)
            rc = git_reference_set_target(&moved, head, b, "merge: fast-forward");
        goto done;
    }
    if ((rc = git_merge_commits(&index, repo, ours, other, NULL)) < 0) goto done;
    if (git_index_has_conflicts(index)) {
        /* Leave the merge open with conflict markers. A clean tree keeps abort safe. */
        git_status_list *dirty = NULL;
        git_status_options status = GIT_STATUS_OPTIONS_INIT;
        git_annotated_commit *incoming = NULL;
        status.flags = 0;
        if ((rc = git_status_list_new(&dirty, repo, &status)) == 0 && git_status_list_entrycount(dirty)) {
            git_error_set_str(GIT_ERROR_MERGE, "This merge has conflicts. Commit or discard your changes first.");
            rc = -1;
        }
        git_status_list_free(dirty);
        if (rc == 0) rc = git_annotated_commit_from_ref(&incoming, repo, theirs);
        if (rc == 0) {
            const git_annotated_commit *heads[] = { incoming };
            opts.checkout_strategy = GIT_CHECKOUT_SAFE | GIT_CHECKOUT_ALLOW_CONFLICTS;
            rc = git_merge(repo, heads, 1, NULL, &opts);
        }
        git_annotated_commit_free(incoming);
        goto done;
    }
    char message[1024];
    snprintf(message, sizeof message, "Merge branch '%s'", git_reference_shorthand(theirs));
    const git_commit *parents[] = { ours, other };
    if ((rc = git_index_write_tree_to(&tree_id, index, repo)) < 0 ||
        (rc = git_tree_lookup(&tree, repo, &tree_id)) < 0 ||
        (rc = git_signature_now(&sig, name, mail)) < 0 ||
        (rc = git_checkout_tree(repo, (git_object *)tree, &opts)) < 0) goto done;
    rc = git_commit_create(&id, repo, "HEAD", sig, sig, NULL, message, tree, 2, parents);
done:
    git_signature_free(sig);
    git_tree_free(tree);
    git_index_free(index);
    git_commit_free(other);
    git_commit_free(ours);
    git_reference_free(moved);
    git_reference_free(head);
    return rc;
}

/* Replays the current branch onto [onto]. Any conflict aborts, leaving everything as it was. */
static int rebase(git_repository *repo, git_reference *onto, const char *name, const char *mail) {
    git_annotated_commit *upstream = NULL;
    git_rebase *r = NULL;
    git_rebase_operation *step = NULL;
    git_signature *sig = NULL;
    git_index *index = NULL;
    git_status_list *dirty = NULL;
    git_status_options status = GIT_STATUS_OPTIONS_INIT;
    git_oid id;
    status.flags = 0;
    int rc = git_status_list_new(&dirty, repo, &status);
    if (rc == 0 && git_status_list_entrycount(dirty)) {
        git_error_set_str(GIT_ERROR_REBASE, "Commit or stash your changes before rebasing.");
        rc = -1;
    }
    if (rc == 0) rc = git_signature_now(&sig, name, mail);
    if (rc == 0) rc = git_annotated_commit_from_ref(&upstream, repo, onto);
    if (rc == 0) rc = git_rebase_init(&r, repo, NULL, upstream, NULL, NULL);
    while (rc == 0 && (rc = git_rebase_next(&step, r)) == 0) {
        if ((rc = git_repository_index(&index, repo)) == 0 && git_index_has_conflicts(index)) {
            git_error_set_str(GIT_ERROR_REBASE, "Rebase hit a conflict, so it was aborted. Merge instead to resolve it.");
            rc = -1;
        }
        git_index_free(index);
        index = NULL;
        if (rc == 0) rc = git_rebase_commit(&id, r, NULL, sig, NULL, NULL);
        if (rc == GIT_EAPPLIED) rc = 0; /* already upstream */
    }
    if (rc == GIT_ITEROVER) rc = git_rebase_finish(r, sig);
    else if (r) {
        /* Keep the original reason; aborting can overwrite it. */
        char reason[512];
        const git_error *e = git_error_last();
        snprintf(reason, sizeof reason, "%s", e && e->message ? e->message : "Rebase failed.");
        git_rebase_abort(r);
        git_error_set_str(GIT_ERROR_REBASE, reason);
    }
    git_status_list_free(dirty);
    git_annotated_commit_free(upstream);
    git_signature_free(sig);
    git_rebase_free(r);
    return rc;
}

/* op: 7 rebase onto, 0 list, 1 create, 2 switch, 3 rename, 4 delete, 5 merge, 6 track a remote branch */
JNIEXPORT jbyteArray JNICALL FN(nativeBranch)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jname, jbyteArray jnew, jbyteArray jauthor, jbyteArray jmail) {
    char *path = cstr(env, jpath), *name = cstr(env, jname), *next = cstr(env, jnew);
    char *author = cstr(env, jauthor), *mail = cstr(env, jmail);
    git_repository *repo = NULL;
    git_reference *ref = NULL, *made = NULL;
    git_commit *commit = NULL;
    git_branch_iterator *it = NULL;
    git_oid id;
    buf b = {0};
    char full[2048];
    put(&b, "ok");
    int rc = git_repository_open(&repo, path);
    if (rc < 0) goto done;
    if (op == 0) {
        git_branch_t type;
        rc = git_branch_iterator_new(&it, repo, GIT_BRANCH_ALL);
        while (rc == 0 && git_branch_next(&ref, &type, it) == 0) {
            const char *shorthand = NULL;
            if (git_reference_type(ref) == GIT_REFERENCE_DIRECT && git_branch_name(&shorthand, ref) == 0) {
                put(&b, type == GIT_BRANCH_REMOTE ? "R" : git_branch_is_head(ref) == 1 ? "H" : "L");
                put(&b, shorthand);
            }
            git_reference_free(ref);
            ref = NULL;
        }
    } else if (op == 1 || op == 6) {
        const char *local = op == 1 ? name : next;
        if (op == 1) rc = git_reference_name_to_id(&id, repo, "HEAD");
        else if ((rc = git_branch_lookup(&ref, repo, name, GIT_BRANCH_REMOTE)) == 0)
            git_oid_cpy(&id, git_reference_target(ref));
        if (rc == 0) rc = git_commit_lookup(&commit, repo, &id);
        if (rc == 0) rc = git_branch_create(&made, repo, local, commit, 0);
        if (rc == 0 && op == 6) rc = git_branch_set_upstream(made, name);
        if (rc == 0) rc = switch_to(repo, git_reference_name(made));
    } else {
        rc = git_branch_lookup(&ref, repo, name, GIT_BRANCH_LOCAL);
        if (rc == GIT_ENOTFOUND && (op == 5 || op == 7)) rc = git_branch_lookup(&ref, repo, name, GIT_BRANCH_REMOTE);
        if (rc == 0 && op == 2) { snprintf(full, sizeof full, "refs/heads/%s", name); rc = switch_to(repo, full); }
        if (rc == 0 && op == 3) rc = git_branch_move(&made, ref, next, 0);
        if (rc == 0 && op == 4) rc = git_branch_delete(ref);
        if (rc == 0 && op == 5) rc = merge(repo, ref, author, mail);
        if (rc == 0 && op == 7) rc = rebase(repo, ref, author, mail);
    }
done:;
    jbyteArray out;
    if (rc < 0) { free(b.data); out = fail(env); } else out = reply(env, &b);
    git_branch_iterator_free(it);
    git_commit_free(commit);
    git_reference_free(made);
    git_reference_free(ref);
    git_repository_free(repo);
    free(path); free(name); free(next); free(author); free(mail);
    return out;
}

/* Patch text: a commit against its first parent, or one file's uncommitted changes. */
JNIEXPORT jbyteArray JNICALL FN(nativeDiff)(JNIEnv *env, jobject self, jbyteArray jpath,
        jbyteArray jcommit, jbyteArray jfile) {
    char *path = cstr(env, jpath), *rev = cstr(env, jcommit), *file = cstr(env, jfile);
    git_repository *repo = NULL;
    git_commit *commit = NULL, *parent = NULL;
    git_tree *old = NULL, *new = NULL;
    git_diff *diff = NULL;
    git_buf text = GIT_BUF_INIT;
    git_diff_options opts = GIT_DIFF_OPTIONS_INIT;
    char *paths[] = { file };
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    if (rc < 0) goto done;
    char *range = strstr(rev, "..");
    if (range) { /* compare two revisions, "from..to" */
        *range = 0;
        char spec[1100];
        snprintf(spec, sizeof spec, "%s^{tree}", rev);
        if ((rc = git_revparse_single((git_object **)&old, repo, spec)) < 0) goto done;
        snprintf(spec, sizeof spec, "%s^{tree}", range + 2);
        if ((rc = git_revparse_single((git_object **)&new, repo, spec)) < 0) goto done;
        rc = git_diff_tree_to_tree(&diff, repo, old, new, &opts);
    } else if (*rev) {
        if ((rc = git_revparse_single((git_object **)&commit, repo, rev)) < 0 ||
            (rc = git_commit_tree(&new, commit)) < 0) goto done;
        if (git_commit_parentcount(commit) &&
            ((rc = git_commit_parent(&parent, commit, 0)) < 0 || (rc = git_commit_tree(&old, parent)) < 0)) goto done;
        if (*file) {
            opts.flags = GIT_DIFF_DISABLE_PATHSPEC_MATCH;
            opts.pathspec.strings = paths;
            opts.pathspec.count = 1;
        }
        rc = git_diff_tree_to_tree(&diff, repo, old, new, &opts);
    } else {
        opts.flags = GIT_DIFF_INCLUDE_UNTRACKED | GIT_DIFF_RECURSE_UNTRACKED_DIRS |
            GIT_DIFF_SHOW_UNTRACKED_CONTENT | GIT_DIFF_DISABLE_PATHSPEC_MATCH;
        opts.pathspec.strings = paths;
        opts.pathspec.count = 1;
        if (git_repository_head_unborn(repo) != 1 &&
            (rc = git_revparse_single((git_object **)&old, repo, "HEAD^{tree}")) < 0) goto done;
        rc = git_diff_tree_to_workdir_with_index(&diff, repo, old, &opts);
    }
    if (rc == 0) rc = git_diff_to_buf(&text, diff, GIT_DIFF_FORMAT_PATCH);
done:;
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else { put(&b, "ok"); put(&b, text.ptr ? text.ptr : ""); out = reply(env, &b); }
    git_buf_dispose(&text);
    git_diff_free(diff);
    git_tree_free(old);
    git_tree_free(new);
    git_commit_free(parent);
    git_commit_free(commit);
    git_repository_free(repo);
    free(path); free(rev); free(file);
    return out;
}

/* op: 0 check, 1 apply to files only, 2 apply and commit. Requires a clean tree; all or nothing. */
JNIEXPORT jbyteArray JNICALL FN(nativePatch)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jpatch, jbyteArray jname, jbyteArray jmail, jbyteArray jmsg, jlong when, jint offset) {
    char *path = cstr(env, jpath), *patch = cstr(env, jpatch);
    char *name = cstr(env, jname), *mail = cstr(env, jmail), *msg = cstr(env, jmsg);
    size_t length = (size_t)(*env)->GetArrayLength(env, jpatch);
    git_repository *repo = NULL;
    git_status_list *dirty = NULL;
    git_diff *diff = NULL;
    git_index *index = NULL;
    git_tree *tree = NULL;
    git_commit *parent = NULL;
    git_signature *author = NULL, *committer = NULL;
    git_oid tree_id, parent_id, id;
    git_status_options status = GIT_STATUS_OPTIONS_INIT;
    git_apply_options apply = GIT_APPLY_OPTIONS_INIT;
    status.flags = GIT_STATUS_OPT_INCLUDE_UNTRACKED;
    buf b = {0};
    char applied[8] = "";
    int rc = git_repository_open(&repo, path);
    if (rc == 0) rc = git_status_list_new(&dirty, repo, &status);
    if (rc == 0 && git_status_list_entrycount(dirty)) {
        git_error_set_str(GIT_ERROR_PATCH, "Commit or discard your current changes before applying a patch.");
        rc = -1;
    }
    if (rc == 0) rc = git_diff_from_buffer(&diff, patch, length);
    if (rc == 0 && !git_diff_num_deltas(diff)) {
        git_error_set_str(GIT_ERROR_PATCH, "No file changes were found in this patch.");
        rc = -1;
    }
    if (rc < 0) goto done;
    if (op == 0) apply.flags = GIT_APPLY_CHECK;
    rc = git_apply(repo, diff, op == 2 ? GIT_APPLY_LOCATION_BOTH : GIT_APPLY_LOCATION_WORKDIR, &apply);
    if (rc == 0 && op == 0) find_applied(repo, diff, applied, sizeof applied);
    if (rc < 0 || op != 2) goto done;
    if ((rc = git_repository_index(&index, repo)) < 0 ||
        (rc = git_index_write_tree(&tree_id, index)) < 0 ||
        (rc = git_tree_lookup(&tree, repo, &tree_id)) < 0 ||
        (rc = when ? git_signature_new(&author, name, mail, when, offset)
                   : git_signature_now(&author, name, mail)) < 0 ||
        (rc = git_signature_now(&committer, name, mail)) < 0) goto done;
    if (git_repository_head_unborn(repo) != 1 &&
        ((rc = git_reference_name_to_id(&parent_id, repo, "HEAD")) < 0 ||
         (rc = git_commit_lookup(&parent, repo, &parent_id)) < 0)) goto done;
    const git_commit *parents[] = { parent };
    rc = git_commit_create(&id, repo, "HEAD", author, committer, NULL, msg, tree, parent ? 1 : 0, parents);
done:;
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else { put(&b, "ok"); put(&b, applied); out = reply(env, &b); }
    git_signature_free(author);
    git_signature_free(committer);
    git_commit_free(parent);
    git_tree_free(tree);
    git_index_free(index);
    git_diff_free(diff);
    git_status_list_free(dirty);
    git_repository_free(repo);
    free(path); free(patch); free(name); free(mail); free(msg);
    return out;
}

/* Puts the newest commit that changed this file: short id, author, summary. */
static void last_change(git_repository *repo, const char *file, buf *b) {
    git_revwalk *walk = NULL;
    git_oid id;
    int found = 0;
    if (git_revwalk_new(&walk, repo) < 0) return;
    git_revwalk_sorting(walk, GIT_SORT_TIME);
    if (git_revwalk_push_head(walk) == 0) {
        for (int n = 0; n < 500 && !found && git_revwalk_next(&id, walk) == 0; n++) {
            git_commit *c = NULL, *p = NULL;
            git_tree *now = NULL, *before = NULL;
            git_tree_entry *x = NULL, *y = NULL;
            if (git_commit_lookup(&c, repo, &id) == 0 && git_commit_tree(&now, c) == 0) {
                if (git_commit_parent(&p, c, 0) == 0) git_commit_tree(&before, p);
                git_tree_entry_bypath(&x, now, file);
                if (before) git_tree_entry_bypath(&y, before, file);
                found = x ? !y || !git_oid_equal(git_tree_entry_id(x), git_tree_entry_id(y)) : y != NULL;
                if (found) {
                    char hex[8];
                    git_oid_tostr(hex, sizeof hex, &id);
                    put(b, hex);
                    put(b, git_commit_author(c)->name);
                    const char *summary = git_commit_summary(c);
                    put(b, summary ? summary : "");
                }
            }
            git_tree_entry_free(x);
            git_tree_entry_free(y);
            git_tree_free(now);
            git_tree_free(before);
            git_commit_free(p);
            git_commit_free(c);
        }
    }
    git_revwalk_free(walk);
}

/* Puts (short id, author, first line, line count) for each blamed run of lines. */
static int blame(git_repository *repo, const char *file, buf *b) {
    git_blame *result = NULL;
    int rc = git_blame_file(&result, repo, file, NULL);
    for (uint32_t i = 0; rc == 0 && i < git_blame_get_hunk_count(result); i++) {
        const git_blame_hunk *h = git_blame_get_hunk_byindex(result, i);
        char text[32];
        git_oid_tostr(text, 8, &h->final_commit_id);
        put(b, text);
        put(b, h->final_signature ? h->final_signature->name : "?");
        snprintf(text, sizeof text, "%zu", h->final_start_line_number);
        put(b, text);
        snprintf(text, sizeof text, "%zu", h->lines_in_hunk);
        put(b, text);
    }
    git_blame_free(result);
    return rc;
}

/* op: 9 blame, 8 last change of a file, 0 tags, 1 tag HEAD, 2 delete tag, 3 remotes, 4 add, 5 set URL, 6 rename, 7 remove */
JNIEXPORT jbyteArray JNICALL FN(nativeManage)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jname, jbyteArray jvalue) {
    char *path = cstr(env, jpath), *name = cstr(env, jname), *value = cstr(env, jvalue);
    git_repository *repo = NULL;
    git_object *head = NULL;
    git_remote *remote = NULL;
    git_strarray list = {0}, problems = {0};
    git_oid id;
    buf b = {0};
    put(&b, "ok");
    int rc = git_repository_open(&repo, path);
    if (rc < 0) goto done;
    if (op == 0) rc = git_tag_list(&list, repo);
    else if (op == 1) {
        rc = git_revparse_single(&head, repo, "HEAD");
        if (rc == 0) rc = git_tag_create_lightweight(&id, repo, name, head, 0);
    } else if (op == 2) rc = git_tag_delete(repo, name);
    else if (op == 3) rc = git_remote_list(&list, repo);
    else if (op == 4) rc = git_remote_create(&remote, repo, name, value);
    else if (op == 5) rc = git_remote_set_url(repo, name, value);
    else if (op == 6) rc = git_remote_rename(&problems, repo, name, value);
    else if (op == 7) rc = git_remote_delete(repo, name);
    else if (op == 8) last_change(repo, name, &b);
    else if (op == 9) rc = blame(repo, name, &b);
    else { /* annotated tag; value is "author\nemail\nmessage" */
        char *mail = strchr(value, '\n'), *text = mail ? strchr(mail + 1, '\n') : NULL;
        git_signature *sig = NULL;
        if (text) {
            *mail++ = 0;
            *text++ = 0;
            rc = git_signature_now(&sig, value, mail);
            if (rc == 0) rc = git_revparse_single(&head, repo, "HEAD");
            if (rc == 0) rc = git_tag_create(&id, repo, name, head, sig, text, 0);
        }
        git_signature_free(sig);
    }
    for (size_t i = 0; rc == 0 && i < list.count; i++) {
        put(&b, list.strings[i]);
        if (op == 3) {
            git_remote *r = NULL;
            if ((rc = git_remote_lookup(&r, repo, list.strings[i])) == 0)
                put(&b, git_remote_url(r) ? git_remote_url(r) : "");
            git_remote_free(r);
        }
    }
done:;
    jbyteArray out;
    if (rc < 0) { free(b.data); out = fail(env); } else out = reply(env, &b);
    git_strarray_dispose(&list);
    git_strarray_dispose(&problems);
    git_remote_free(remote);
    git_object_free(head);
    git_repository_free(repo);
    free(path); free(name); free(value);
    return out;
}

/* op: 0 keep ours, 1 keep theirs, 2 mark resolved, 3 abort, 4 is merging, 5 finish merge */
JNIEXPORT jbyteArray JNICALL FN(nativeResolve)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jfile, jbyteArray jmsg, jbyteArray jname, jbyteArray jmail) {
    char *path = cstr(env, jpath), *file = cstr(env, jfile), *msg = cstr(env, jmsg);
    char *name = cstr(env, jname), *mail = cstr(env, jmail);
    git_repository *repo = NULL;
    git_index *index = NULL;
    git_blob *blob = NULL;
    git_commit *ours = NULL, *theirs = NULL;
    git_tree *tree = NULL;
    git_signature *sig = NULL;
    git_oid tree_id, id;
    buf b = {0};
    char full[4096];
    struct stat st;
    int rc = git_repository_open(&repo, path);
    if (rc < 0) goto done;
    if (op == 4) goto done;
    if ((rc = git_repository_index(&index, repo)) < 0) goto done;
    snprintf(full, sizeof full, "%s%s", git_repository_workdir(repo), file);
    if (op <= 1) {
        const git_index_entry *base, *our, *their;
        if ((rc = git_index_conflict_get(&base, &our, &their, index, file)) < 0) goto done;
        const git_index_entry *side = op == 0 ? our : their;
        if (side) {
            if ((rc = git_blob_lookup(&blob, repo, &side->id)) < 0) goto done;
            FILE *f = fopen(full, "wb");
            size_t size = (size_t)git_blob_rawsize(blob);
            int bad = !f || (size && fwrite(git_blob_rawcontent(blob), 1, size, f) != size);
            if (f && fclose(f) != 0) bad = 1;
            if (bad) { git_error_set_str(GIT_ERROR_OS, "Couldn't write the file."); rc = -1; goto done; }
        } else remove(full);
    }
    if (op <= 2) {
        rc = lstat(full, &st) == 0 ? git_index_add_bypath(index, file) : git_index_remove_bypath(index, file);
        if (rc == 0) rc = git_index_write(index);
    } else if (op == 3) {
        if ((rc = git_revparse_single((git_object **)&ours, repo, "HEAD")) == 0 &&
            (rc = git_reset(repo, (git_object *)ours, GIT_RESET_HARD, NULL)) == 0)
            rc = git_repository_state_cleanup(repo);
    } else {
        if (git_index_has_conflicts(index)) {
            git_error_set_str(GIT_ERROR_MERGE, "Resolve every conflict first.");
            rc = -1;
        } else if ((rc = git_revparse_single((git_object **)&ours, repo, "HEAD")) == 0 &&
            (rc = git_revparse_single((git_object **)&theirs, repo, "MERGE_HEAD")) == 0 &&
            (rc = git_index_write_tree(&tree_id, index)) == 0 &&
            (rc = git_tree_lookup(&tree, repo, &tree_id)) == 0 &&
            (rc = git_signature_now(&sig, name, mail)) == 0) {
            const git_commit *parents[] = { ours, theirs };
            rc = git_commit_create(&id, repo, "HEAD", sig, sig, NULL, msg, tree, 2, parents);
            if (rc == 0) rc = git_repository_state_cleanup(repo);
        }
    }
done:;
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else {
        put(&b, "ok");
        if (op == 4 && git_repository_state(repo) == GIT_REPOSITORY_STATE_MERGE) put(&b, "merging");
        out = reply(env, &b);
    }
    git_signature_free(sig);
    git_tree_free(tree);
    git_commit_free(theirs);
    git_commit_free(ours);
    git_blob_free(blob);
    git_index_free(index);
    git_repository_free(repo);
    free(path); free(file); free(msg); free(name); free(mail);
    return out;
}

static int put_stash(size_t index, const char *message, const git_oid *id, void *payload) {
    put(payload, message);
    return 0;
}

static int refuse(const char *why) {
    git_error_set_str(GIT_ERROR_REPOSITORY, why);
    return -1;
}

/* Folds HEAD into its parent, keeping the parent's author and both messages. */
static int squash(git_repository *repo, git_signature *committer) {
    git_commit *top = NULL, *below = NULL, *base = NULL;
    git_tree *tree = NULL;
    git_reference *head = NULL, *moved = NULL;
    git_oid id;
    char message[8192];
    int rc = git_repository_head(&head, repo);
    if (rc == 0) rc = git_reference_peel((git_object **)&top, head, GIT_OBJECT_COMMIT);
    if (rc == 0) rc = git_commit_parent(&below, top, 0);
    if (rc == 0) rc = git_commit_parent(&base, below, 0);
    if (rc == 0) rc = git_commit_tree(&tree, top);
    if (rc == 0) {
        snprintf(message, sizeof message, "%s\n%s", git_commit_message(below), git_commit_message(top));
        const git_commit *parents[] = { base };
        rc = git_commit_create(&id, repo, NULL, git_commit_author(below), committer, NULL, message, tree, 1, parents);
    }
    if (rc == 0) rc = git_reference_set_target(&moved, head, &id, "rebase: squash");
    git_reference_free(moved);
    git_reference_free(head);
    git_tree_free(tree);
    git_commit_free(base);
    git_commit_free(below);
    git_commit_free(top);
    return rc;
}

/* First-parent ids from HEAD down to [last], newest first. Merges can't be rewritten. */
static int chain(git_repository *repo, const char *last, buf *b) {
    git_commit *c = NULL, *parent = NULL;
    int rc = git_revparse_single((git_object **)&c, repo, "HEAD");
    for (int n = 0; rc == 0 && n < 50; n++) {
        char hex[GIT_OID_SHA1_HEXSIZE + 1];
        git_oid_tostr(hex, sizeof hex, git_commit_id(c));
        if (git_commit_parentcount(c) != 1) break;
        put(b, hex);
        if (!strcmp(hex, last)) { git_commit_free(c); return 0; }
        rc = git_commit_parent(&parent, c, 0);
        git_commit_free(c);
        c = parent;
    }
    git_commit_free(c);
    git_error_set_str(GIT_ERROR_REBASE, "Pick a commit on this branch, within 50 commits, with no merges above it.");
    return -1;
}

/* op: 9 squash, 10 chain, 0 stash, 1 list, 2 pop, 3 drop, 4 revert, 5 soft, 6 mixed, 7 hard reset */
JNIEXPORT jbyteArray JNICALL FN(nativeHistory)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jarg, jbyteArray jname, jbyteArray jmail) {
    char *path = cstr(env, jpath), *arg = cstr(env, jarg);
    char *name = cstr(env, jname), *mail = cstr(env, jmail);
    git_repository *repo = NULL;
    git_index *index = NULL;
    git_commit *commit = NULL, *head = NULL;
    git_tree *tree = NULL;
    git_signature *sig = NULL;
    git_status_list *dirty = NULL;
    git_status_options status = GIT_STATUS_OPTIONS_INIT;
    git_oid id, tree_id;
    buf b = {0};
    status.flags = 0;
    put(&b, "ok");
    int rc = git_repository_open(&repo, path);
    if (rc == 0 && op != 1 && git_repository_state(repo) != GIT_REPOSITORY_STATE_NONE)
        rc = refuse("Finish or abort the current merge first.");
    if (rc == 0 && (op == 2 || op == 4 || op == 8)) {
        rc = git_status_list_new(&dirty, repo, &status);
        if (rc == 0 && git_status_list_entrycount(dirty)) rc = refuse("Commit or stash your changes first.");
    }
    if (rc < 0) goto done;
    if (op == 9) {
        if ((rc = git_signature_now(&sig, name, mail)) == 0) rc = squash(repo, sig);
    } else if (op == 10) {
        rc = chain(repo, arg, &b);
    } else if (op == 0) {
        if ((rc = git_signature_now(&sig, name, mail)) == 0)
            rc = git_stash_save(&id, repo, sig, NULL, GIT_STASH_INCLUDE_UNTRACKED);
    } else if (op == 1) {
        rc = git_stash_foreach(repo, put_stash, &b);
    } else if (op == 2) {
        size_t n = (size_t)atoi(arg);
        if ((rc = git_stash_apply(repo, n, NULL)) == 0 && (rc = git_repository_index(&index, repo)) == 0) {
            if (git_index_has_conflicts(index)) {
                if ((rc = git_revparse_single((git_object **)&head, repo, "HEAD")) == 0 &&
                    (rc = git_reset(repo, (git_object *)head, GIT_RESET_HARD, NULL)) == 0)
                    rc = refuse("This stash conflicts with the current commit. It was kept.");
            } else rc = git_stash_drop(repo, n);
        }
    } else if (op == 3) {
        rc = git_stash_drop(repo, (size_t)atoi(arg));
    } else if ((rc = git_revparse_single((git_object **)&commit, repo, arg)) == 0) {
        if (op >= 5 && op <= 7) {
            git_reset_t type = op == 5 ? GIT_RESET_SOFT : op == 6 ? GIT_RESET_MIXED : GIT_RESET_HARD;
            rc = git_reset(repo, (git_object *)commit, type, NULL);
        } else if (git_commit_parentcount(commit) != 1) {
            rc = refuse("Merge commits and the first commit can't be reverted or cherry-picked here.");
        } else if ((rc = git_revparse_single((git_object **)&head, repo, "HEAD")) == 0 &&
                   (rc = git_signature_now(&sig, name, mail)) == 0 &&
                   (rc = op == 8 ? git_cherrypick(repo, commit, NULL) : git_revert(repo, commit, NULL)) == 0 &&
                   (rc = git_repository_index(&index, repo)) == 0) {
            char message[1024];
            const char *summary = git_commit_summary(commit);
            snprintf(message, sizeof message, "Revert \"%s\"", summary ? summary : "");
            if (git_index_has_conflicts(index)) {
                rc = git_reset(repo, (git_object *)head, GIT_RESET_HARD, NULL);
                if (rc == 0) rc = refuse("This conflicts with the current branch. Nothing was changed.");
            } else if ((rc = git_index_write_tree(&tree_id, index)) == 0 &&
                       (rc = git_tree_lookup(&tree, repo, &tree_id)) == 0) {
                const git_commit *parents[] = { head };
                rc = git_commit_create(&id, repo, "HEAD", op == 8 ? git_commit_author(commit) : sig, sig, NULL,
                    op == 8 ? git_commit_message(commit) : message, tree, 1, parents);
            }
            git_repository_state_cleanup(repo);
        }
    }
done:;
    jbyteArray out;
    if (rc < 0) { free(b.data); out = fail(env); } else out = reply(env, &b);
    git_status_list_free(dirty);
    git_signature_free(sig);
    git_tree_free(tree);
    git_commit_free(head);
    git_commit_free(commit);
    git_index_free(index);
    git_repository_free(repo);
    free(path); free(arg); free(name); free(mail);
    return out;
}

/* op: 0 read progress (phase, done, total), 1 cancel */
JNIEXPORT jbyteArray JNICALL FN(nativeTask)(JNIEnv *env, jobject self, jint op) {
    buf b = {0};
    put(&b, "ok");
    if (op == 1) atomic_store(&cancelled, 1);
    else {
        long values[] = { atomic_load(&phase), atomic_load(&done_count), atomic_load(&total_count) };
        for (int i = 0; i < 3; i++) {
            char text[24];
            snprintf(text, sizeof text, "%ld", values[i]);
            put(&b, text);
        }
    }
    return reply(env, &b);
}

/* The raw bytes of the HEAD commit, which is what a signature covers. */
JNIEXPORT jbyteArray JNICALL FN(nativeSignable)(JNIEnv *env, jobject self, jbyteArray jpath) {
    char *path = cstr(env, jpath);
    git_repository *repo = NULL;
    git_odb *odb = NULL;
    git_odb_object *object = NULL;
    git_oid id;
    jbyteArray out = NULL;
    if (git_repository_open(&repo, path) == 0 && git_reference_name_to_id(&id, repo, "HEAD") == 0 &&
        git_repository_odb(&odb, repo) == 0 && git_odb_read(&object, odb, &id) == 0) {
        jsize n = (jsize)git_odb_object_size(object);
        out = (*env)->NewByteArray(env, n);
        if (out) (*env)->SetByteArrayRegion(env, out, 0, n, git_odb_object_data(object));
    }
    git_odb_object_free(object);
    git_odb_free(odb);
    git_repository_free(repo);
    free(path);
    return out;
}

/* Replaces HEAD with the same commit carrying a signature. */
JNIEXPORT jbyteArray JNICALL FN(nativeSign)(JNIEnv *env, jobject self, jbyteArray jpath,
        jbyteArray jcontent, jbyteArray jsignature) {
    char *path = cstr(env, jpath), *content = cstr(env, jcontent), *signature = cstr(env, jsignature);
    git_repository *repo = NULL;
    git_reference *head = NULL, *moved = NULL;
    git_oid id;
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    if (rc == 0) rc = git_commit_create_with_signature(&id, repo, content, signature, "gpgsig");
    if (rc == 0) rc = git_repository_head(&head, repo);
    if (rc == 0) rc = git_reference_set_target(&moved, head, &id, "commit: signed");
    jbyteArray out;
    if (rc < 0) out = fail(env);
    else { put(&b, "ok"); out = reply(env, &b); }
    git_reference_free(moved);
    git_reference_free(head);
    git_repository_free(repo);
    free(path); free(content); free(signature);
    return out;
}

/* op: 0 list (name, path), 1 add at [value] for branch [name], 2 remove a clean worktree */
JNIEXPORT jbyteArray JNICALL FN(nativeWorktree)(JNIEnv *env, jobject self, jint op, jbyteArray jpath,
        jbyteArray jname, jbyteArray jvalue) {
    char *path = cstr(env, jpath), *name = cstr(env, jname), *value = cstr(env, jvalue);
    git_repository *repo = NULL, *linked = NULL;
    git_worktree *tree = NULL;
    git_reference *branch = NULL;
    git_status_list *dirty = NULL;
    git_strarray names = {0};
    buf b = {0};
    put(&b, "ok");
    int rc = git_repository_open(&repo, path);
    if (rc < 0) goto done;
    if (op == 0) {
        rc = git_worktree_list(&names, repo);
        for (size_t i = 0; rc == 0 && i < names.count; i++) {
            if ((rc = git_worktree_lookup(&tree, repo, names.strings[i])) == 0) {
                put(&b, names.strings[i]);
                put(&b, git_worktree_path(tree));
            }
            git_worktree_free(tree);
            tree = NULL;
        }
    } else if (op == 1) {
        git_worktree_add_options opts = GIT_WORKTREE_ADD_OPTIONS_INIT;
        rc = git_branch_lookup(&branch, repo, name, GIT_BRANCH_LOCAL);
        if (rc == 0) opts.ref = branch;
        if (rc == 0 || rc == GIT_ENOTFOUND) rc = git_worktree_add(&tree, repo, name, value, &opts);
    } else {
        git_status_options status = GIT_STATUS_OPTIONS_INIT;
        status.flags = GIT_STATUS_OPT_INCLUDE_UNTRACKED;
        rc = git_worktree_lookup(&tree, repo, name);
        if (rc == 0 && git_worktree_validate(tree) == 0) {
            rc = git_repository_open_from_worktree(&linked, tree);
            if (rc == 0) rc = git_status_list_new(&dirty, linked, &status);
            if (rc == 0 && git_status_list_entrycount(dirty)) {
                git_error_set_str(GIT_ERROR_WORKTREE, "That worktree has uncommitted changes.");
                rc = -1;
            }
        }
        if (rc == 0) {
            git_worktree_prune_options prune = GIT_WORKTREE_PRUNE_OPTIONS_INIT;
            prune.flags = GIT_WORKTREE_PRUNE_VALID | GIT_WORKTREE_PRUNE_WORKING_TREE;
            rc = git_worktree_prune(tree, &prune);
        }
    }
done:;
    jbyteArray out;
    if (rc < 0) { free(b.data); out = fail(env); } else out = reply(env, &b);
    git_status_list_free(dirty);
    git_strarray_dispose(&names);
    git_reference_free(branch);
    git_worktree_free(tree);
    git_repository_free(linked);
    git_repository_free(repo);
    free(path); free(name); free(value);
    return out;
}
