#!/usr/bin/env bash
#
# Smoke test for the giveaway API.
#
# Registers three users, logs each in for a JWT, then exercises the
# contact-visibility rule and all four claim outcomes over real tokens.
#
# Every run uses fresh emails, so it is safe to run repeatedly against the
# same database and works against a freshly wiped one. Nothing is seeded by
# hand any more — the API creates its own users through /auth/register.
#
# Usage:
#   ./scripts/smoke.sh                       # localhost:8080
#   ./scripts/smoke.sh https://example.com   # a deployed instance
#
# Prerequisites for the default target: docker compose up -d, app on 8080.

set -euo pipefail

BASE=${1:-http://localhost:8080}
RUN=$(date +%s)-$$
PASSWORD=smoke-test-password

ok()   { echo "ok    $1"; }
fail() { echo "FAIL  $1"; exit 1; }

# status METHOD PATH [TOKEN] [JSON-BODY] → the HTTP status code, nothing else
status() {
  local method=$1 path=$2 token=${3:-} payload=${4:-}
  local args=(-s -o /dev/null -w '%{http_code}' -X "$method" "$BASE$path")
  [ -n "$token" ]   && args+=(-H "Authorization: Bearer $token")
  [ -n "$payload" ] && args+=(-H 'Content-Type: application/json' -d "$payload")
  curl "${args[@]}"
}

# body METHOD PATH [TOKEN] [JSON-BODY] → the response body
# Fails loudly if the status is not 2xx, rather than handing malformed
# JSON to python three steps later.
body() {
  local method=$1 path=$2 token=${3:-} payload=${4:-}
  local args=(-s -w '\n%{http_code}' -X "$method" "$BASE$path")
  [ -n "$token" ]   && args+=(-H "Authorization: Bearer $token")
  [ -n "$payload" ] && args+=(-H 'Content-Type: application/json' -d "$payload")
  local out code
  out=$(curl "${args[@]}")
  code=${out##*$'\n'}
  out=${out%$'\n'*}
  case "$code" in
    2*) printf '%s' "$out" ;;
    *)  echo "FAIL  $method $path -> $code" >&2
        echo "      $out" >&2
        exit 1 ;;
  esac
}

# field KEY-PATH   e.g. field '["user"]["id"]'   — reads stdin, prints '' for null
field() {
  python3 -c "import sys,json; v=json.load(sys.stdin)$1; print('' if v is None else v)"
}

# account DISPLAY-NAME → "<token> <user-id>"
account() {
  local name=$1
  local email
  email="$(echo "$name" | tr '[:upper:]' '[:lower:]')-$RUN@test.local"
  body POST /auth/register '' \
    "{\"displayName\":\"$name\",\"email\":\"$email\",\"password\":\"$PASSWORD\"}" >/dev/null
  body POST /auth/login '' \
    "{\"email\":\"$email\",\"password\":\"$PASSWORD\"}" \
    | python3 -c 'import sys,json; d=json.load(sys.stdin); print(d["token"], d["user"]["id"])'
}

echo "--- target $BASE"

echo "--- registering and logging in three users"
read -r HAMEED_TOKEN HAMEED_ID <<< "$(account Hameed)"
read -r BOB_TOKEN    BOB_ID    <<< "$(account Bob)"
read -r CAROL_TOKEN  CAROL_ID  <<< "$(account Carol)"
ok "three users registered and issued tokens"

echo "--- a write without a token is refused"
got=$(status POST /items '' '{"title":"x","description":"x","category":"BOOKS","area":"Luton","contact":"07700 900000"}')
[ "$got" = "401" ] || fail "anonymous post expected 401, got $got"
ok "anonymous post -> 401"

echo "--- creating an item as Hameed"
ITEM_JSON=$(body POST /items "$HAMEED_TOKEN" '{
  "title": "Blue two-seater sofa",
  "description": "Good condition, collection only",
  "category": "FURNITURE",
  "area": "Luton",
  "contact": "07700 900000"
}')
ITEM=$(printf '%s' "$ITEM_JSON" | field '["id"]')
poster=$(printf '%s' "$ITEM_JSON" | field '["postedByName"]')
[ "$poster" = "Hameed" ] || fail "poster taken from the token expected Hameed, got '$poster'"
ok "item $ITEM posted, attributed to $poster from the token"

echo "--- the old identity header is now ignored"
# Bob's token, Hameed's id in the header. Before JWT this forged the poster.
hdr_json=$(curl -s -X POST "$BASE/items" \
  -H "Authorization: Bearer $BOB_TOKEN" \
  -H "Giveaway-User-Id: $HAMEED_ID" \
  -H 'Content-Type: application/json' \
  -d '{"title":"Header probe","description":"x","category":"OTHER","area":"Luton","contact":"07700 900001"}')
hdr_poster=$(printf '%s' "$hdr_json" | field '["postedByName"]')
[ "$hdr_poster" = "Bob" ] || fail "header overrode the token: posted as '$hdr_poster'"
ok "Giveaway-User-Id header cannot override the token"

echo "--- contact visibility"
anon_contact=$(body GET "/items/$ITEM" '' | field '["contact"]')
[ -z "$anon_contact" ] || fail "anonymous reader saw contact: $anon_contact"
ok "anonymous reader sees no contact"

bob_contact=$(body GET "/items/$ITEM" "$BOB_TOKEN" | field '["contact"]')
[ -z "$bob_contact" ] || fail "bob saw contact before claiming: $bob_contact"
ok "bob sees no contact before claiming"

poster_contact=$(body GET "/items/$ITEM" "$HAMEED_TOKEN" | field '["contact"]')
[ -n "$poster_contact" ] || fail "the poster could not see their own contact"
ok "the poster sees their own contact"

echo "--- claim outcomes"
# expect LABEL WANTED-STATUS TOKEN
expect() {
  local label=$1 want=$2 token=$3 got
  got=$(status POST "/items/$ITEM/claim" "$token")
  [ "$got" = "$want" ] && ok "$label -> $got" || fail "$label expected $want, got $got"
}

expect "bob claims"        200 "$BOB_TOKEN"
expect "bob claims again"  200 "$BOB_TOKEN"
expect "hameed own item"   403 "$HAMEED_TOKEN"
expect "carol too late"    409 "$CAROL_TOKEN"

claimed_contact=$(body GET "/items/$ITEM" "$BOB_TOKEN" | field '["contact"]')
[ -n "$claimed_contact" ] || fail "bob could not see contact after claiming"
ok "bob sees the contact once he has claimed"

echo "--- browsing stays public"
got=$(status GET /items)
[ "$got" = "200" ] || fail "anonymous browse expected 200, got $got"
ok "anonymous browse -> 200"

total=$(body GET "/items?area=Luton" | field '["page"]["totalElements"]')
[ "$total" -ge 2 ] || fail "area filter returned $total, expected at least 2"
ok "area filter returns $total items"

empty=$(body GET "/items?area=Nowhere-$RUN" | field '["page"]["totalElements"]')
[ "$empty" = "0" ] || fail "filter for a nonexistent area returned $empty"
ok "filter for an unused area returns 0"

echo
echo "all passed"
