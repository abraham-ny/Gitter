#include <jni.h>
#include <git2.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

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
    return git_libgit2_init() < 0 ? JNI_ERR : JNI_VERSION_1_6;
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
    opts.flags = GIT_STATUS_OPT_INCLUDE_UNTRACKED | GIT_STATUS_OPT_RECURSE_UNTRACKED_DIRS;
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

/* Stages everything (including deletions) and commits it. */
JNIEXPORT jbyteArray JNICALL FN(nativeCommit)(JNIEnv *env, jobject self, jbyteArray jpath,
        jbyteArray jmsg, jbyteArray jname, jbyteArray jmail) {
    char *path = cstr(env, jpath), *msg = cstr(env, jmsg);
    char *name = cstr(env, jname), *mail = cstr(env, jmail);
    git_repository *repo = NULL;
    git_index *index = NULL;
    git_tree *tree = NULL;
    git_commit *parent = NULL;
    git_signature *sig = NULL;
    git_oid tree_id, parent_id, id;
    buf b = {0};
    jbyteArray out = NULL;
    if (git_repository_open(&repo, path) < 0 || git_repository_index(&index, repo) < 0 ||
        git_index_add_all(index, NULL, GIT_INDEX_ADD_DEFAULT, NULL, NULL) < 0 ||
        git_index_update_all(index, NULL, NULL, NULL) < 0 || git_index_write(index) < 0 ||
        git_index_write_tree(&tree_id, index) < 0 || git_tree_lookup(&tree, repo, &tree_id) < 0 ||
        git_signature_now(&sig, name, mail) < 0) goto error;
    if (git_repository_head_unborn(repo) != 1) {
        if (git_reference_name_to_id(&parent_id, repo, "HEAD") < 0 ||
            git_commit_lookup(&parent, repo, &parent_id) < 0) goto error;
    }
    if (parent ? git_oid_equal(&tree_id, git_commit_tree_id(parent)) : git_index_entrycount(index) == 0) {
        put(&b, "error");
        put(&b, "There is nothing to commit.");
        out = reply(env, &b);
        goto done;
    }
    const git_commit *parents[] = { parent };
    if (git_commit_create(&id, repo, "HEAD", sig, sig, NULL, msg, tree, parent ? 1 : 0, parents) < 0) goto error;
    put(&b, "ok");
    out = reply(env, &b);
    goto done;
error:
    out = fail(env);
done:
    git_signature_free(sig);
    git_commit_free(parent);
    git_tree_free(tree);
    git_index_free(index);
    git_repository_free(repo);
    free(path); free(msg); free(name); free(mail);
    return out;
}

/* ok, then triples of (short id, author, summary), newest first, up to 100 */
JNIEXPORT jbyteArray JNICALL FN(nativeLog)(JNIEnv *env, jobject self, jbyteArray jpath) {
    char *path = cstr(env, jpath);
    git_repository *repo = NULL;
    git_revwalk *walk = NULL;
    git_oid id;
    buf b = {0};
    int rc = git_repository_open(&repo, path);
    free(path);
    if (rc < 0) return fail(env);
    put(&b, "ok");
    if (git_repository_head_unborn(repo) != 1) {
        if (git_revwalk_new(&walk, repo) < 0 || git_revwalk_push_head(walk) < 0) {
            free(b.data);
            git_revwalk_free(walk);
            git_repository_free(repo);
            return fail(env);
        }
        git_revwalk_sorting(walk, GIT_SORT_TOPOLOGICAL | GIT_SORT_TIME);
        for (int i = 0; i < 100 && git_revwalk_next(&id, walk) == 0; i++) {
            git_commit *c = NULL;
            if (git_commit_lookup(&c, repo, &id) < 0) break;
            char hex[8];
            git_oid_tostr(hex, sizeof hex, &id);
            put(&b, hex);
            put(&b, git_commit_author(c)->name);
            const char *summary = git_commit_summary(c);
            put(&b, summary ? summary : "");
            git_commit_free(c);
        }
    }
    git_revwalk_free(walk);
    git_repository_free(repo);
    return reply(env, &b);
}
