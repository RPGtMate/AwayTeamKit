#!/bin/zsh
# publish.sh VERSION APK ["what is new"]: the news come from tools/news/VERSION.json (language code -> text, "en" at least), as a list under "Fixed:" and "New:". Copies this project without private/ to the public one, checks it, and pushes source, APK, latest.json and the tag.
set -e; V=$1; APK=${2:A}; W=${0:A:h:h}; J=$W/tools/news/$V.json; NEWS="${3:-$(python3 -I -c "import json,sys; print(json.load(open(sys.argv[1]))['en'])" $J)}"; A=$W/../AwayTeamKit; T=$'\n\n'"${TRAILER:-}"
[[ -z $(git -C $W status --porcelain) ]] || { echo "commit first"; exit 1; }
python3 -I $W/tools/check_sources.py || { echo "sounds without a source, stopped"; exit 1; }
cd $A; git checkout -q main; git rm -rq --cached .; find . -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +; git -C $W archive HEAD -- . ':!private' | tar x -C $A; git add -A
if git grep --cached -nIiE "$(whoami)|/Users/[a-z]|192\.168\.|BEGIN [A-Z ]*PRIVATE" -- . ':!tools/publish.sh'; then echo "private data, stopped"; exit 1; fi
export GIT_COMMITTER_NAME=RPGtMate GIT_COMMITTER_EMAIL=RPGtMate@users.noreply.github.com GIT_AUTHOR_NAME=RPGtMate GIT_AUTHOR_EMAIL=RPGtMate@users.noreply.github.com
git commit -q -m "AwayTeamKit $V"$'\n\n'"$NEWS$T"; git tag v$V; git checkout -q apk; cp $APK awayteamkit-$V.apk
python3 -I - $V "$NEWS" $J <<'P'
import hashlib,json,os,sys
v,news,j=sys.argv[1:]; bodies=json.load(open(j)) if os.path.exists(j) else {}; f=f'awayteamkit-{v}.apk'; d=open(f,'rb').read()
json.dump({'tag_name':'v'+v,'body':news,'bodies':bodies,'assets':[{'name':f,'size':len(d),'digest':'sha256:'+hashlib.sha256(d).hexdigest(),'browser_download_url':f'https://raw.githubusercontent.com/RPGtMate/AwayTeamKit/apk/{f}'}]},open('latest.json','w'),indent=1)
open('notes.md','w').write(news+'\n')
P
git add -A; git commit -q -m "AwayTeamKit $V, signed APK"; git checkout -q main; git push -q origin apk main; git push -q origin v$V; echo "published $V"
