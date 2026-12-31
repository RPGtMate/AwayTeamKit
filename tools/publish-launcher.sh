#!/bin/zsh
# publish-launcher.sh VERSION APK: PADDLauncher, apart from the kit: tag launcher-vVERSION, launcher.json and the APK on the branch "apk". The news come from tools/news/launcher-VERSION.json.
set -e; V=$1; APK=${2:A}; W=${0:A:h:h}; J=$W/tools/news/launcher-$V.json; NEWS="$(python3 -I -c "import json,sys; print(json.load(open(sys.argv[1]))['en'])" $J)"; A=$W/../AwayTeamKit; T=$'\n\n'"${TRAILER:-}"
[[ -z $(git -C $W status --porcelain) ]] || { echo "commit first"; exit 1; }
source $W/tools/source.sh
git diff --cached --quiet || git commit -q -m "PADDLauncher $V"$'\n\n'"$NEWS$T"; git tag launcher-v$V; git checkout -q apk; cp $APK paddlauncher-$V.apk
python3 -I - $V "$NEWS" $J <<'P'
import hashlib,json,sys
v,news,j=sys.argv[1:]; f=f'paddlauncher-{v}.apk'; d=open(f,'rb').read()
json.dump({'tag_name':'v'+v,'body':news,'bodies':json.load(open(j)),'assets':[{'name':f,'size':len(d),'digest':'sha256:'+hashlib.sha256(d).hexdigest(),'browser_download_url':f'https://raw.githubusercontent.com/RPGtMate/AwayTeamKit/apk/{f}'}]},open('launcher.json','w'),indent=1)
open('launcher-notes.md','w').write(news+'\n')
P
git rm -rq --ignore-unmatch private; git add paddlauncher-$V.apk launcher.json launcher-notes.md; git commit -q -m "PADDLauncher $V, signed APK$T"; git checkout -q main; git push -q origin apk main; git push -q origin launcher-v$V; echo "published PADDLauncher $V"
