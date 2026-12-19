# One Worktree per PR

Make every change in its own git worktree, branched from a fresh `origin/main` before the first edit, without being asked. Never edit, branch or commit in the main checkout, which stays on `main`. Several sessions share it, and a broad `git add` or a branch switch there once swept one session's work into another's PR.

```bash
main=$(git rev-parse --show-toplevel)
wt="$(dirname "$main")/FattoreStreet-<branch, with / replaced by ->"
git -C "$main" fetch origin
git -C "$main" worktree add -b <branch> "$wt" origin/main
for f in django/mysite/.env springboot/.env; do
  if [ -f "$main/$f" ]; then cp "$main/$f" "$wt/$f"; else echo "no $f; skipped"; fi
done
```

The `.env` files are git-ignored. Without `django/mysite/.env`, Django tests fail on a missing `SECRET_KEY`; without `springboot/.env`, local Spring Boot runs lack their DB settings. Tell the user which one was skipped. Never export `SECRET_KEY` in the shell instead. Work in the worktree with absolute paths. Once the PR has merged, remove the worktree, and delete the branch only if `git merge-base --is-ancestor <branch> origin/main` passes.

## Skip When

- Cloud sessions: the container is ephemeral, used by one session, and given an assigned branch. Work on that branch in place.
- Continuing an existing PR that already has a worktree.
- The user asks to work in the main checkout.
