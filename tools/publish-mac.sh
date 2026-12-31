#!/bin/zsh
# publish-mac.sh VERSION DMG: after publish.sh. Puts the disk image alone on the branch "mac" (one commit, replaced each time, so that old images do not stay in the history).
# The workflow on that branch adds it to the release of VERSION. When it can be loaded, latest.json learns of it, and the Mac app offers it.
set -e; V=$1; DMG=${2:A}; W=${0:A:h:h}; A=$W/../AwayTeamKit; F=AwayTeamKit-$V.dmg; URL=https://github.com/RPGtMate/AwayTeamKit/releases/download/v$V/$F; T=$'\n\n'"${TRAILER:-}"
(( $(stat -f %z $DMG) < 100000000 )) || { echo "GitHub takes no file of 100 MB"; exit 1; }
git -C $A rev-parse -q --verify refs/tags/v$V >/dev/null || { echo "no tag v$V, publish.sh first"; exit 1; }
export GIT_COMMITTER_NAME=RPGtMate GIT_COMMITTER_EMAIL=RPGtMate@users.noreply.github.com GIT_AUTHOR_NAME=RPGtMate GIT_AUTHOR_EMAIL=RPGtMate@users.noreply.github.com
D=$(mktemp -d); trap "rm -rf $D" EXIT; git -C $D init -q -b mac; cp $DMG $D/$F; git -C $A show apk:notes.md > $D/notes.md; mkdir -p $D/.github/workflows
cat > $D/.github/workflows/mac.yml <<Y
name: mac
on:
  push:
    branches: [mac]
permissions:
  contents: write
jobs:
  mac:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - env:
          GH_TOKEN: \${{ github.token }}
        run: |
          gh release upload v$V $F --clobber --repo "\$GITHUB_REPOSITORY"
          gh release edit v$V --notes-file notes.md --repo "\$GITHUB_REPOSITORY"
Y
git -C $D add -A; git -C $D commit -q -m "AwayTeamKit $V for macOS$T"; git -C $D push -q -f git@github.com:RPGtMate/AwayTeamKit.git mac
sum=$(shasum -a 256 $DMG | cut -d' ' -f1); echo "pushed, waiting for the release"
for i in {1..20}; do sleep 30; curl -sfL -o $D/back.dmg $URL && [[ $(shasum -a 256 $D/back.dmg | cut -d' ' -f1) == $sum ]] && ok=1 && break; done
[[ -n $ok ]] || { echo "not on the release after 10 minutes; latest.json is unchanged"; exit 1; }
cd $A; git checkout -q apk
python3 -I - $F $sum $(stat -f %z $DMG) $URL <<'P'
import json,sys
f,s,n,u=sys.argv[1:]; j=json.load(open('latest.json')); j['assets']=[a for a in j['assets'] if not a['name'].endswith('.dmg')]+[{'name':f,'size':int(n),'digest':'sha256:'+s,'browser_download_url':u}]
json.dump(j,open('latest.json','w'),indent=1)
P
git commit -q -am "AwayTeamKit $V, disk image for macOS$T"; git checkout -q main; git push -q origin apk; echo "published $F"
