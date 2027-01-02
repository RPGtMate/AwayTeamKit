#!/bin/zsh
# publish-extension.sh NAME: puts dist/NAME-VERSION.zip (made by extension.py) into the public project and writes the list that the apps read. A version that is there already never changes.
set -e; N=$1; W=${0:A:h:h}; A=$W/../AwayTeamKit; V=$(python3 -I -c "import json,sys; print(json.load(open(sys.argv[1]))['version'])" $W/extensions/$N/about.json); F=$N-$V.zip
[[ -z $(git -C $W status --porcelain) ]] || { echo "commit first"; exit 1; }
git -C $A fetch -q origin; [[ $(git -C $A rev-parse apk) == $(git -C $A rev-parse origin/apk) ]] || { echo "the public copy and GitHub differ: bring them together first"; exit 1; }
cd $A; git checkout -q apk; [[ ! -e extensions/$F ]] || { git checkout -q main; echo "$F is there already: give it a new version"; exit 1; }
mkdir -p extensions; cp $W/dist/$F extensions/
python3 -I - $W/dist/$F $F <<'P'
import json,os,sys,zipfile
f,name=sys.argv[1:]; x=json.loads(zipfile.ZipFile(f).read('extension.json')); x.pop('files'); x.update(url='https://raw.githubusercontent.com/RPGtMate/AwayTeamKit/apk/extensions/'+name, size=os.path.getsize(f))
old=json.load(open('extensions.json'))['extensions'] if os.path.exists('extensions.json') else []
json.dump({'extensions':sorted([e for e in old if e['id']!=x['id']]+[x],key=lambda e:e['id'])},open('extensions.json','w'),ensure_ascii=False,indent=1)
P
export GIT_COMMITTER_NAME=RPGtMate GIT_COMMITTER_EMAIL=RPGtMate@users.noreply.github.com GIT_AUTHOR_NAME=RPGtMate GIT_AUTHOR_EMAIL=RPGtMate@users.noreply.github.com
git add extensions extensions.json; git commit -q -m "Extension $N $V"$'\n\n'"${TRAILER:-}"; git checkout -q main; git push -q origin apk; echo "published $F"
