# Verification on 8 December 2026
Compiled with JDK 25 using --release 11 and ran through the normal console entry point in an empty temporary directory. Synthetic cases only.

| Check | Observed result |
|---|---|
| First launch and manager sign-in | Account created and authenticated |
| Record 8 cases out of 24, minimum 18 | 16 remaining and warning shown |
| Withdraw 20 from 16 | Rejected and balance preserved |
| Receive 10, second product holds 10 | First balance 26, recursive total 36 |
| Change threshold to 26 | Manager operation accepted |
| Movement records | Manager recorded for opening stock and reason retained for withdrawal |
| Staff attempts manager option 7 | Rejected with manager-only message |
| Restart app | Staff can sign in and total remains 36 |
| Five invalid passwords across launches | Correct password blocked during lock period |
| Case-insensitive search and manager count correction | Found Green Apple, corrected 26 to 22 and recorded reason in history |
| Account file | Test password absent in plaintext |
| Interrupted history write | Restart restored the new count and exactly one complete movement |

The lock timestamp was verified to be approximately ten minutes ahead. Expiry was not timed in real time.

## Windows launcher regression

On Windows with Temurin 25.0.1, the original ZIP accepted one answer at a time but stalled at the first password prompt when several answers were queued together. The repaired launcher completed both console runs. In the prompted run the password stayed hidden. Input typed before the password prompt can still be visible.

The repaired copy also passed the inventory scenario, staff role checks, case-insensitive search, physical-count correction, sign-in and counts after restart, persisted lockout, recovery from a partial movement write, and sign-in with synthetic files created by the original ZIP. Separate launcher runs verified the missing-source and missing-JDK messages and status code 1. Compilation used `--release 11` and execution used JDK 25.

## Password mask and recovery

The updated Windows launcher compiled the native console helper and showed stars in a Windows console. A Caps Lock input event produced the warning. Backspace edited the masked password, and both prompted entry and queued sign-in reached the correct test account. The separate Java regression run exercised password confirmation, code rotation, rejection of the used code and previous password, shared lockout across login and recovery, and the absence of sample passwords and codes in the TSV. It also verified the stock demo, staff restrictions, file journal and account migration from the earlier six-column file.
