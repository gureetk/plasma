#!/usr/bin/env bash
# The files of the release before (released/) and of the draft (draft/), which only its own list shows.
# The draft may still be on its way: its eight files are waited for.
set -e
files() { gh api "repos/$GITHUB_REPOSITORY/releases?per_page=30" --jq ".[] | select(.tag_name==\"$NEW\") | .assets[] | select(.state==\"uploaded\") | \"\(.id) \(.name)\""; }
gh release download "$BEFORE" -R "$GITHUB_REPOSITORY" -D released
for try in $(seq 120); do
  [ "$(files | wc -l)" -ge 8 ] && break
  sleep 15
done
gh api "repos/$GITHUB_REPOSITORY/releases?per_page=30" --jq ".[] | select(.tag_name==\"$NEW\") | \"\(.tag_name) draft=\(.draft) \(.name)\""
mkdir -p draft
files | while read -r id name; do
  gh api -H 'Accept: application/octet-stream' "repos/$GITHUB_REPOSITORY/releases/assets/$id" > "draft/$name"
done
ls -l draft released
