# Connecting a companion app to LYRA

LYRA is the hub. A companion app is a separate product with its own process, storage and release
cycle; LYRA gives a client a *space* in it, shows the app as a tab of the client's portal, and shows
the therapist a short state of the work. LYRA never copies an app's mechanics into its own tables.

Polaris Atlas is the first such app and the reference implementation
(a separate project, not in this repository; locally on port 8802). **A second app needs no change in LYRA's code** — an
entry in `app.apps` and the endpoints below. `ClientAppTest.a_second_app_needs_no_change_in_lyra`
holds that promise.

## 1. Registration

```yaml
# backend/src/main/resources/application.yml
app:
  apps:
    - code: my_app                 # stable id, [a-z_]+; used in URLs and in client_apps.app_code
      name: My App                 # shown to the therapist
      tab: My App                  # the label of the portal tab
      summary: …                   # for the therapist choosing
      client-summary: …            # for the person whose space it is
      base-url: ${KABINET_APP_MYAPP_URL:http://localhost:8803}
      service-key: ${KABINET_APP_MYAPP_KEY:}     # no key → visible, not connectable
```

Two secrets never reach a browser: the **service key** (LYRA → app, header `X-Polaris-Key`) and the
**space id**. The portal reaches the app only through LYRA's proxy, which signs a five-minute claim
`X-Polaris-Auth: <space>.<expiry>.<hmac-sha256(key, space.expiry)>`.

## 2. What the app serves (service API — service key required)

| Call | Purpose |
| --- | --- |
| `GET /api/manifest` | What the app is. Drives every dialog and card in LYRA. See §3. |
| `POST /api/spaces` `{label, capabilities?, setup?, kind?, ephemeral?}` → `{space, token, url}` | A space for one client. `kind: "demo"` allows a fabricated past; `ephemeral: true` is swept after two days (therapist's preview). |
| `GET /api/spaces/{space}/progress` | Short state for the therapist's card. Must include `status`, and should include `card` and `facts` (§4). Never notes or journal text. |
| `PATCH /api/spaces/{space}/capabilities` | Change what the client may do. |
| `POST /api/spaces/{space}/capabilities/{name}/restore` | Bring back what a switched-off right had hidden. |
| `POST /api/spaces/{space}/revoke` `{grace_days}` → `{status: "grace", days_left, grace_until}` | Therapist took access away; the grace window starts. LYRA owns the length (`app.app-grace-days`) and sends it; the app answers with the last day as a date, and LYRA counts down to *that* date so the two screens cannot disagree. |
| `POST /api/spaces/{space}/reopen` | Same space again. **404/410 only if the space is really gone** — LYRA creates a new one only then. **409 if the client keeps it**: LYRA notes that and makes a new space for the new work. Anything else is "app is not answering" and the client's space is left alone. |
| anything listed in `accepts` / `prescriptions` | e.g. `PUT /api/spaces/{space}/mood`, `GET …/spheres`, `POST …/goals`. |

The service API (`/api/spaces…`, `/s/…`) is blocked in LYRA's proxy in both raw and decoded spelling;
the real lock is that no proxy forwards the service key.

## 3. The manifest

```jsonc
{
  "version": 1, "id": "my_app",
  "name": {"uk": "…", "en": "…"}, "tab": {…}, "summary": {…}, "client_summary": {…},
  "capabilities": [ {"key": "goals", "default": true, "label": {…}, "hint": {…}} ],
  "setup": [
    {"key": "intro",         "type": "text",    "max": 400, "label": {…}, "placeholder": {…}, "hint": {…}},
    {"key": "start_program", "type": "toggle",  "default": true, "label": {…}, "hint": {…}},
    {"key": "length_days",   "type": "number",  "min": 7, "max": 90, "default": 21, "when": "start_program", "label": {…}},
    {"key": "rest_weekday",  "type": "weekday", "nullable": true, "default": 0, "when": "start_program", "label": {…}, "none": {…}}
  ],
  "accepts": ["mood"],                 // what LYRA may push in; not listed → never sent
  "prescriptions": [ {"key": "goal", "label": {…}} ],   // what a therapist can set inside a space
  "preview": true,                      // supports an ephemeral preview space
  "keep": "api/space/claim"             // the in-app POST by which a client keeps their space
}
```

* Every text is `{uk, en}`; LYRA picks the language of whoever is reading.
* `setup` is a flat form. `when` names a toggle: the field is hidden, and not sent, while it is off.
  LYRA sends only visible, filled-in fields, verbatim, as the `setup` object of `POST /api/spaces`.
* LYRA caches the manifest for ten minutes; an app that stops answering keeps the last one it gave.
* `keep` matters: LYRA watches that call go through the portal proxy and, from then on, serves the space
  to the client for good and shows it as `status: "personal"`. The app must refuse it (409) unless access
  has been closed — «keep» on a live space would be a way out of the therapist's limits — and must refuse
  `reopen` on a kept space. An app without `keep` loses the client their tab when the grace days end;
  LYRA also asks `/progress` for recently closed spaces and reads `status: "personal"` as kept.
* The limits in `setup` must sit inside what the app enforces; the manifest is the form, not the lock.
* An app without a manifest still connects, with no rights, no setup form and the legacy card.

## 4. Progress: `card` and `facts`

```jsonc
"card":  {"title": "Кайдзен-марафон",
          "step":  {"at": 14, "of": 21, "label": {"uk": "День {at} з {of}", "en": "Day {at} of {of}"}},
          "today": {"done": 3, "required": 5, "label": {"uk": "Сьогодні: {done} з {required}", …}}},
"facts": [ {"key": "adherence", "label": {"uk": "Виконання", "en": "Adherence"}, "value": "86%"} ]
```

`card` is what the *client* sees on their own day: never a percentage, never a streak. `facts` are
for the *therapist's* card. `card: null` means "nothing running" — LYRA draws no card rather than one
full of dashes.

## 5. The frame and the bridge

The app is served at `/api/portal/{token}/app/{code}/…` on LYRA's origin, with
`?embed=1&lang=…&theme=light|dark&skin=…`. Responses get a CSP whose `connect-src`, `form-action`
and `base-uri` are scoped to that prefix, so the app's script cannot reach the rest of LYRA — fetch
through `document.baseURI`, never an absolute path.

Messages (same origin only; never `'*'`):

| Out of the app | Into the app |
| --- | --- |
| `atlas:ready {sections:[{id,label}], route}` | `atlas:navigate {route}` |
| `atlas:route {route}` | `atlas:theme {theme, skin}` |
| `atlas:height {height}` | `atlas:lang {lang}` |
| | `atlas:viewport {top, height}` — which slice of the frame is on screen |

Embedded, the app draws **content only**: no sidebar, no title, no theme switch — the host owns the
chrome, and the app hands over its navigation as data. It takes the host's skin as *form* as well as
colour (`--r-*`, `--pad`, `--elev`) and the host's typefaces, keeps its body transparent so the
portal's living ground shows through, and centres dialogs on `--host-top/--host-h`.

## 6. Rules an app inherits

* No streaks and no marks out of a hundred on the screen of a person's day.
* The interface shows data and never explains itself.
* A revoked space stays the client's for the grace window (`app.app-grace-days`, three — Taras's
  decision; a setting, not a constant of nature). Inside it they can keep the space, and a kept space is
  theirs: no therapist can reopen it, and they reach it through LYRA for as long as their link lives.
  Of one client's spaces in one app LYRA shows the live one, else one whose days are running, else the
  newest kept — an older kept space behind a newer one is not addressable yet.
* To be noticed, «keep» has to be POSTed through LYRA's proxy while access is closed. LYRA also reads
  `/progress` of recently closed spaces (for `grace + 2` days) and takes `status: "personal"` as kept.
* A revocation counts only when the app has answered it; LYRA reports anything else to the therapist.
  (An app that is no longer configured is not asked: there is nobody to tell, and access closes in LYRA.)
* A GET never writes; a network call never happens inside a transaction.
