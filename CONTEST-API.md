# Contest server API

Use an HTTPS Wavelog 3.2.7 or compatible server and an API v2 bearer token. Both modes need `qso:read` and `qso:write`.

- **Contest** also needs `contest:read` and `contest:write`. Create the session in Wavelog first. Its `station_id` supplies your identity and location. Session `settings.exchangefields` selects serials (`stx`, `srx`), text (`stx_string`, `srx_string`) and their locator (`gridsquare`).
- **POTA** also needs `station:read`. Choose a station location. Its `pota` value supplies `my_pota_ref` for activations. The other station’s `pota_ref` is required for hunting and optional for activations. The app saves directly to Wavelog without creating or linking a contest session.

## Local log and ADIF

The offline log stores [ADIF 3.1.8](https://www.adif.org/318/ADIF_318.htm) fields in SQLite. An export groups one station callsign, own park and UTC day. It includes `MY_POTA_REF` and `POTA_REF` when present, plus the corresponding `MY_SIG`, `MY_SIG_INFO`, `SIG` and `SIG_INFO` for [POTA park-to-park credit](https://docs.pota.app/docs/activator_reference/park_2_park.html).

Manual sync uses the POTA token scopes for all local logs. It converts ADIF dates and MHz to Wavelog dates and Hz, submits each contact to a matching station and saves the returned ID. An interrupted attempt is checked by its original marker on the same server and station before a retry is offered. Synced contacts stay local and are skipped in subsequent uploads. Sync does not download QSOs or link them to contest sessions.

## Requests

The app appends `/index.php/api/v2` to the server URL. It sends UTF-8 JSON with `Authorization: Bearer <token>` and reads Wavelog’s `data`, `meta`, and `error` envelopes.

| Request | Purpose |
| --- | --- |
| [`GET /station`](https://docs.wavelog.org/developer/api-v2/station/) | List station profiles and parks for POTA. |
| `GET /contest` | List the token owner’s sessions and their station profile IDs. |
| `POST /qso` | Log a contact against that station profile and read its new QSO ID. |
| `PATCH /contest/{id}` | For contests only, link the QSO to the session with `{"link_qso_ids":[4886]}`. |
| `GET /qso` | On an interrupted save, look up the contact by station, callsign, and UTC date. |

Example QSO body for a 144.300 MHz contact.

```json
{
  "station_profile_id": 1,
  "call": "DK2XYZ",
  "band": "2m",
  "freq": 144300000,
  "mode": "SSB",
  "qso_date": "2026-03-21",
  "time_on": "143210",
  "rst_sent": "59",
  "rst_rcvd": "57",
  "stx": "001",
  "srx": "005",
  "gridsquare": "JO63",
  "comment": "Ham Contest Quicklog a44b14f1-2965-4d3c-8526-d29469f549d5"
}
```

The app converts MHz to Hz for JSON and derives the band from ADIF’s band table. It stores a unique marker in the QSO comment for recovery. **Check and finish logging** searches for that marker and finishes any required contest link. If the POST outcome is unknown, the app leaves the request pending until you check or discard it.

[Wavelog Contest API](https://docs.wavelog.org/developer/api-v2/contest/) · [Wavelog QSO API](https://docs.wavelog.org/developer/api-v2/qso/) · [ADIF 3.1.8 specification](https://www.adif.org/318/ADIF_318.htm)

[SpotHole](https://spothole.app/apidocs) provides spots and alerts. Contacts entered here go to the configured logging server.
