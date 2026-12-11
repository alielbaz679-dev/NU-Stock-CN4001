# NU Stock: Inventory Tracking Application

**Course:** CN4001 Software Development  
**Project stage:** FINAL  
**Original presentation team:** Donut Redeem It  
**Working-code contributor:** Ali Maged Elbaz  
**Student ID (EUE):** 25101791  
**UEL student email:** u3207362@uel.ac.uk  
**Student contribution note:** The working-code submission was prepared and submitted by Ali Maged Elbaz alone. No other student group members contributed to this milestone.  
**Customer:** NU sparkling water (university prototype)

## Overview
Following an interview with the NU team, the original student group changed its earlier customer-ordering proposal (NU Connect) into **NU Stock**, a small internal inventory application. NU currently tracks supplies through Excel. This offline Java console prototype offers a straightforward way for staff to record stock changes, see movement history and identify low stock. It uses **fictional test data**, not NU's confidential records, and is not an official production system.

## Requirements
- Java Development Kit (JDK) 11 or newer
- No external libraries or Internet required
- The Windows launcher uses the .NET Framework compiler included with many Windows installations for the console mask and Caps Lock indicator. It falls back to Java's hidden password entry when the helper cannot start.

## Run it
On Windows, extract the whole ZIP into a writable folder and double-click `Run_NU_Stock.cmd`. Use a JDK 11 or newer with `java` and `javac` on PATH. Alternatively, open a terminal in the extracted project folder, then run:

```bash
javac -encoding UTF-8 --release 11 -d out src/NuStock.java
java -cp out NuStock
```

**Important:** Run from the project root, because the application saves data in its `data/` directory.

On the first run, create a manager username and password. Use at least eight characters with a letter and a digit. Save the one-time recovery code somewhere private, then log in. **No preset account or password is shipped.** The Windows launcher displays stars as you type and shows a Caps Lock warning. Wait for the password prompt before typing. Use test credentials when demonstrating from an IDE or through redirected input.

### Forgot your password?

Choose **2 Forgot password** from the sign-in menu. Enter the username and saved recovery code, then enter and confirm the new password. Save the replacement recovery code. The used code stops working as soon as the new password is saved. The app stores only password hashes and recovery-code digests. Accounts from the earlier ZIP receive a recovery code after the first successful sign-in to this version.

## How to demonstrate
1. Create the manager account on first launch.
2. Log in as the manager.
3. Choose **7 Add a product**: `Green Apple cases`, opening quantity `24`, minimum `18`.
4. Choose **3 Record stock OUT**: product ID `1`, quantity `8`, reason `Event sampling`.
5. The system shows **24 - 8 = 16**, then displays a **LOW STOCK** warning.
6. Attempt to remove `20` cases. The system rejects the request because only `16` remain.
7. Choose **4 View movement history** to see the dated records.
8. Choose **6 Total stock** to demonstrate the recursive sum method.
9. Choose **8 Create staff account**, log out, log in as staff, and observe that the manager-only options do not appear.

## Requirements mapped to code
| CN4001 requirement | Where it appears |
|---|---|
| Variables and data types | `Product` quantity, threshold, ID; `User` role, login state |
| Keyboard input (Scanner) | `readInt` parses numbers with Scanner. On Windows the optional keyboard helper owns interactive reads and masks secret input. Otherwise the Java Console masks passwords, or Scanner reads redirected input. |
| Input validation | Numeric ranges, valid names/passwords, negative-stock prevention |
| Selection | `if/else`, `switch` in `mainMenu` |
| Loops | Main login/menu loops; product/user searches |
| Methods | Separate methods for login, stock in/out, viewing stock, etc. |
| Recursion | `recursiveSum(products, start, end)` with a base case |
| Secure login | PBKDF2-HMAC-SHA256 salted password hashes, manager/staff roles, one-time recovery codes and a shared lockout for sign-in and recovery |
| Safe error messages | Generic login failures; no stack traces or secret values printed |

## Security notes
- Passwords are **not** saved as readable text. Each user gets a random salt and a PBKDF2 hash.
- Accounts lock for 10 minutes after five failed sign-in or recovery checks. The lock state is saved to disk.
- Recovery codes come from a secure random generator. A successful reset rotates the code and replaces the password hash atomically.
- Staff cannot create other accounts, products, or modify low-stock thresholds.
- The program rejects invalid quantities and stock withdrawals greater than available stock.
- Data files are stored locally without encryption. A file lock permits one running instance per data directory. This makes the project suitable as a **learning prototype**, not a production system. Use test data, not confidential NU business records.

## Files
- `src/NuStock.java`: all Java source code
- `src/ConsoleInput.cs`: optional Windows keyboard and display helper. Java handles login, recovery, roles and stock operations.
- `data/.gitkeep`: empty folder used for local data
- `.gitignore`: excludes user accounts, local stock records and compiled classes from GitHub
- `TESTING.md`: executed test results


## Final menu additions
10 searches by product name or exact product ID. 11 allows a manager to enter a verified physical count and mandatory reason.

## Final submission
The lecturer's brief calls for an update to the existing Milestone 2 repository and its link to the TA. This local ZIP is ready for review. Keep live inventory, account records and recovery codes private.

## Startup recovery
A pending journal records the inventory snapshot, movement and previous history length. After an interrupted update the next launch replays the snapshot and writes the event at its original offset. The data folder must stay together. Back up the folder while the app is closed.
