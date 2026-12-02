# NU Stock: Manual Test Checklist

- [ ] First launch asks you to create a manager account.
- [ ] Manager login with correct password succeeds.
- [ ] Incorrect password produces a safe generic error.
- [ ] Three failed password attempts trigger a temporary 60-second lock.
- [ ] Add Green Apple cases: opening quantity 24, minimum 18.
- [ ] Record 8 cases OUT: quantity becomes 16 and low-stock warning appears.
- [ ] Attempt to remove 20 cases: app rejects it and quantity stays 16.
- [ ] Record 10 cases IN: quantity becomes 26.
- [ ] Movement history shows dates, accounts, actions and reasons.
- [ ] Recursive total sums the quantities of registered products.
- [ ] Create a staff account and verify manager-only options are unavailable.
- [ ] Invalid menu and numeric inputs do not crash the app.
- [ ] Inventory persists after exiting and restarting.

## Explanation for TA

"We interviewed NU about its operations and learned that the team currently uses Excel to track supplies. We proposed NU Stock to help employees record inventory changes and spot low quantities more easily. The Java prototype supports manager and staff accounts, stock IN/OUT, movement history, warnings, and basic security protections. We use simulated inventory numbers, not real internal records."
