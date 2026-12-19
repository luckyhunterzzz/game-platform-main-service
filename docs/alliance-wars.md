# Alliance wars API

Base path `/api/v1/public/alliances/{id}`. All endpoints require a signed-in alliance member.
Owners and managers may scan, review incoming rows, edit attacks and manage aliases.

| Method and path | Response |
| --- | --- |
| POST /requests | Optional JSON body with a `message` of up to 200 characters. Only the message is shown to reviewers. |
| GET /statistics | Blue roster, totals and per-player metrics across wars |
| GET /wars/{warId}/statistics?team=BLUE | One war, BLUE by default or RED |
| POST /wars/{warId}/scan | Multipart field `file`. Original OCR fields plus `review` |
| GET /wars/{warId}/attacks | Current revision and saved rows |
| PUT /wars/{warId}/attacks | Replace confirmed rows using the current revision |
| GET /wars/{warId}/attacks/review | Possible duplicates already saved |
| POST /wars/{warId}/attacks/review | Check incoming rows only, with the current revision |
| GET /aliases | Blue aliases for this alliance |
| POST /aliases | Link two existing blue names using `{"alias":"Nebo[JIC]","canonicalName":"Nebo[ЛС]"}` |
| DELETE /aliases?alias=... | Undo a link. URL-encode the exact alias |

## Import

1. Read the current history. Keep its revision as a string.
2. Scan one screenshot. Use zero-based `review.findings[].row` to highlight a row.
   Optional `left` and `right` contain a suggested name and reason.
   `savedRow` points to a saved row, `earlierRow` to an earlier incoming row. Index 0 is valid.
   Matching requires at least two consecutive rows with the same teams, names and scores in order.
   A warning alone cannot prove a duplicate.
3. Use OCR names and patterns only during review. They are not stored with confirmed attacks.
   The browser retains pending files only. After reload, scan the pending file again. For a second review,
   POST only new rows as `{revision, attacks}`. Review never saves or removes rows.
4. PUT all retained and new rows together, up to 2,000. An empty array clears this war.
   Use the returned revision next time. On 409 reload history and review unsaved edits again.

Example row

```json
{
  "leftName": "Nebo[ЛС]", "team": "BLUE", "score": 35, "rightName": "Unknown",
  "targetDefeated": true, "cleanup": true
}
```

`team` is the attacker's team. Set `targetDefeated` to true for a win, false for a failure,
or null if unknown. Set `cleanup` to true for an attempt against an already damaged defense,
false for a full defense, or null if unknown. Preserve both fields on edits.
`outcome` is derived. Leave both flags null for automatic estimates. Only send explicit
flags to override an estimate. Never copy computed flags into the manual fields.

## Estimation

Each side has 1,500 points split over 1–30 defenses. Use the defending side's size.
The estimated kill threshold is ceil(0.95 × 1500 / defenders). At 30 players this is 48.
A cleanup total of 53 or 54 is plausible. This heuristic does not know actual team strength.

History defaults to oldest first. Set the top-level field `newestFirst` to true on PUT
if the entire list is in reverse chronological order. Omitting it keeps the stored setting.
Submit all screenshots in a consistent order. The API returns rows in the submitted order.
The calculation groups attacks by defending team and nickname and resets after a kill.
Use distinct nicknames for reliable chains. Unknown targets never share accumulated damage.

| Attempts against one 30-player defense | Outcome |
| --- | --- |
| 15 | FAIL_FULL_ATTACK |
| 15 + 15 | FAIL_CLEANUP |
| 15 + 15 + 24 | SUCCESS_CLEANUP |
| Next attack for 50 | SUCCESS_ONE_SHOT |

Each saved row includes a read-only `estimate` with effective flags, mean, threshold,
accumulated points and `needsReview`. Statistics include provisional classifications
and count flagged attacks separately. Unresolved results stay out of the success rate.

## Statistics

`warsCreated` includes empty wars. `totals.wars` and `players[].metrics.wars` count distinct wars
with recorded activity. Defenders appear even if they never attacked.
`successPercent` is 100 × wins / (wins + failures), or null with no known outcomes.
Successful cleanups count as wins. Points and defenses include unknown outcomes.
The same red placeholder groups enemy names within a war. Blue statistics remain separate.
Aliases affect blue statistics and suggestions without rewriting the original attack history.
Use the statistics endpoints for merged totals. Alias chains and cycles are rejected.
