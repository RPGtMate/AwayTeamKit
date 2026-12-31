# Sourced by the publish scripts, with W (this project) and A (the public copy): brings the source over without private/, checks it, and signs as the project.
cd $A; git checkout -q main; git rm -rq --cached .; find . -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +; git -C $W archive HEAD -- . ':!private' | tar x -C $A; git add -A
if git grep --cached -nIiE "$(whoami)|/Users/[a-z]|192\.168\.|BEGIN [A-Z ]*PRIVATE" -- . ':!tools/source.sh'; then echo "private data, stopped"; exit 1; fi
export GIT_COMMITTER_NAME=RPGtMate GIT_COMMITTER_EMAIL=RPGtMate@users.noreply.github.com GIT_AUTHOR_NAME=RPGtMate GIT_AUTHOR_EMAIL=RPGtMate@users.noreply.github.com
