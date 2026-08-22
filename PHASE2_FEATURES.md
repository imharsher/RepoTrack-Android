# RepoTrack V2.0 – Field & Bandhan Supervisor Features

Built on the latest V4 no-PIN / 10,044-case project.

## HDFC Repo Agent workspace
- Field Recovery Center
- Priority scoring (0–100)
- High-priority case list
- Call customer + call history
- Navigate to customer address
- One-tap field visit result + remarks
- Existing visit photos retained
- Follow-up center
- Recovery performance cards

## Bandhan Collection Supervisor workspace
- Separate Bandhan dashboard
- Dynamic Bandhan portfolio count
- Bucket X
- Bucket 1
- Bucket 2
- TWL loan cases
- All Bandhan cases
- Bandhan outstanding POS
- Collection performance
- Bandhan Field Mode

## Data behavior
- Portfolio matching is tolerant of values such as `HDFC`, `HDFC BANK`, `BANDHAN`, and `BANDHAN BANK`.
- Bucket matching normalizes `BUCKET X`, `X`, `BUCKET 1`, etc.
- The canonical asset remains 10,044 cases.
- Tracking fields including call history and visit photos are preserved across data canonicalization.
- No 4-digit PIN is included.
