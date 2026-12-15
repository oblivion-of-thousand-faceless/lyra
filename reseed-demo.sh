#!/bin/bash
# Reseeds the demo cabinet: delete the account, register it again, load the example data.
# Written as a script because the delete is irreversible and has to be run by hand.
#
# The token is read from the cookie jar, never from a Set-Cookie header. Spring issues that
# header only when it mints a new token, so the second read (after the delete) came back
# empty, every write that followed was rejected as a forged request, and the run ended with a
# deleted account and no replacement.
set -e
BASE=${1:-http://localhost:8810}
EMAIL=demo@lyra.local
PASS=demo-demo-demo-1
JAR=$(mktemp)

csrf() {
  curl -s -c "$JAR" -b "$JAR" "$BASE/api/auth/csrf" -o /dev/null
  awk '$6 == "XSRF-TOKEN" { print $7 }' "$JAR" | tail -1
}

post() { # method url body label
  code=$(curl -s -o /dev/null -w '%{http_code}' -X "$1" -b "$JAR" -c "$JAR" \
    -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $(csrf)" \
    ${3:+-d "$3"} "$BASE$2")
  echo "$4 $code"
  case "$code" in 2*) ;; *) FAILED="$FAILED $4=$code" ;; esac
}

post POST /api/auth/login "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}" login
post DELETE /api/account "{\"password\":\"$PASS\"}" deleted
post POST /api/auth/register "{\"email\":\"$EMAIL\",\"password\":\"$PASS\",\"name\":\"Демо Терапевт\"}" registered
post POST /api/demo/seed '' seeded

rm -f "$JAR"
[ -z "$FAILED" ] && echo "done" || { echo "FAILED:$FAILED"; exit 1; }
