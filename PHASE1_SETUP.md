# RepoTrack V4 Phase 1

## Included
- Smart dashboard metrics (existing dashboard retained)
- Firebase Email/Password team login
- My Cases view based on the signed-in email
- Case assignment by team-member email
- Updated By / Updated At audit fields
- Search across Loan A/C, Registration, Customer and Model Name
- Compact Case Share action
- Stable Firebase case IDs fixed to use Registration + Loan A/C
- Existing realtime sync retained

## Firebase Authentication setup
1. Open Firebase Console for project `repotrack-17082`.
2. Go to Authentication -> Sign-in method.
3. Enable Email/Password.
4. Go to Authentication -> Users and create an account for each team member.
5. In RepoTrack, sign in using that email/password.

## Case assignment
Open a case -> Edit Vehicle Tracking -> Case Assignment. Enter the team member's Firebase login email.
That user can open Dashboard -> My Cases.

## Case sharing format
The Share Case button produces exactly this compact order:
`customer-loan-bkt-pos-model-regnum-engine-chassis-portfolio`

Empty fields are sent as `NA`. Hyphens inside a field are replaced with spaces so the separators remain unambiguous.

## Important
The current Realtime Database rules in the existing project may still be open for testing. Before production, restrict reads/writes to authenticated users and add role-based permissions.
