# Bandhan Paid Matching

Scope: Bandhan Bank, Bucket X / Bucket 1 / Bucket 2.

Match key: Loan A/C number.

User-provided status rules:
- NORM = paid
- STAB = paid
- ROLL BACK = paid (especially relevant to Bucket 2)
- RF = unpaid / no payment this month

The paid file contains 436 rows. 405 match Bandhan X/1/2 cases. The remaining Bandhan X/1/2 cases are marked RF / NOT PAID because they are not present in the paid file.

The APK keeps these separate from the normal case-tracking Status:
- bucketStatus
- paymentStatus
