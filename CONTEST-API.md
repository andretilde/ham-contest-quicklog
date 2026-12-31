# Contest server API

The app uses the existing **Wavelog API v2**. Enter the HTTPS URL of a Wavelog 3.2.7 or compatible server and an API v2 bearer token with `contest:read`, `contest:write`, `qso:read`, and `qso:write`. Create the contest session in Wavelog first. The selected session’s station profile supplies your own station identity.

The app appends `/index.php/api/v2` to the server URL. It sends UTF-8 JSON with `Authorization: Bearer <token>` and reads Wavelog’s `data`, `meta`, and `error` envelopes.

| Request | Purpose |
| --- | --- |
| `GET /contest` | List the token owner’s sessions and their station profile IDs. |
| `POST /qso` | Log a contact against that station profile and read its new QSO ID. |
| `PATCH /contest/{id}` | Link the QSO to the session with `{"link_qso_ids":[4886]}`. |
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
  "stx_string": "001 JO62",
  "srx_string": "005 JO63",
  "gridsquare": "JO63",
  "comment": "Ham Contest Quicklog a44b14f1-2965-4d3c-8526-d29469f549d5"
}
```

The app converts MHz to Hz for JSON and derives the band from ADIF’s band table. It stores a unique marker in the QSO comment for recovery. **Check and finish logging** searches for that marker and completes the contest link if found. If the POST outcome is unknown, the app leaves the request pending until you check or discard it.

[Wavelog Contest API](https://docs.wavelog.org/developer/api-v2/contest/) · [Wavelog QSO API](https://docs.wavelog.org/developer/api-v2/qso/) · [ADIF 3.1.8 specification](https://www.adif.org/318/ADIF_318.htm)

[SpotHole](https://spothole.app/apidocs) provides spots and alerts. Contacts entered here go to the configured logging server.
