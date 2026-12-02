# NU Stock: Inventory Tracking Application

**Course:** CN4001 Software Development  
**Milestone:** 2, working Java code  
**Original presentation team:** Donut Redeem It  
**Milestone 2 sole student contributor:** Ali Maged Elbaz  
**Student ID (EUE):** 25101791  
**UEL student email:** u3207362@uel.ac.uk  
**Student contribution note:** This Milestone 2 submission was prepared and submitted by Ali Maged Elbaz alone. No other student group members contributed to this milestone.  
**Customer:** NU sparkling water (university prototype)

## Overview
Following an interview with the NU team, the original student group changed its earlier customer-ordering proposal (NU Connect) into **NU Stock**, a small internal inventory application. NU currently tracks supplies through Excel. This offline Java console prototype offers a straightforward way for staff to record stock changes, see movement history and identify low stock. It uses **fictional test data**, not NU's confidential records, and is not an official production system.

## How to run
Requires Java JDK 11+ and no external libraries. Run these commands from the repository root:

```bash
javac -d out src/NuStock.java
java -cp out NuStock
```

On first launch, create your own manager account with a password of at least eight characters containing letters and digits. No default account or password is supplied.

## Demonstration
1. Log in as manager and select **7. Add a product**.
2. Add `Green Apple cases`, starting quantity `24`, minimum `18`.
3. Select **3. Record stock OUT**, product ID `1`, quantity `8`, reason `Event sampling`.
4. Observe `24 - 8 = 16` and the low-stock warning.
5. Try removing `20` units. The app rejects it because only `16` remain.
6. Choose **4. View movement history** and **6. Total stock (recursive method)**.
7. Create a staff account using menu option **8**, then sign in as staff to demonstrate role restrictions.

## CN4001 requirement mapping

| Requirement | Implementation |
|---|---|
| Variables and types | `Product` and `User` fields |
| Scanner | `Scanner IN` for input |
| Validation | `readInt`, password checks, product names, negative stock prevention |
| Selection | `switch` and `if/else` in menus and stock operations |
| Loops | Menu loops, searches and product iteration |
| Methods | Login, stock operations, views, saving/loading |
| Recursion | `recursiveSum(products, index)` |
| Secure login | Salted PBKDF2-HMAC-SHA256 password hashes, roles and a temporary lockout after three failed attempts |
| Safe errors | Generic login errors and no stack traces on the console |

## Files
- `src/NuStock.java`: complete source code
- `TESTING.md`: manual verification checklist
- `.gitignore`: excludes compiled output and runtime records
- `data/.gitkeep`: holds the folder where the program saves its data

Runtime records in `data/*.tsv` are local only. Passwords are hashed, and no real customer information should be used. The application does not provide encrypted data storage or multi-user concurrency, so it is a learning prototype rather than a production deployment.
