# RepoTrack Firebase Realtime Database setup

This build uses **Firebase Realtime Database**, matching the database shown in the Firebase Console screenshot.

Database URL:
`https://repotrack-17082-default-rtdb.firebaseio.com`

## 1. Enable Realtime Database

In Firebase Console for project `repotrack-17082`:
- Build -> Realtime Database
- Create/enable the database in `us-central1` (the existing database is already present).

## 2. Temporary testing rules

For two-device testing only, set Realtime Database Rules to:

```json
{
  "rules": {
    ".read": true,
    ".write": true
  }
}
```

Do not use these open rules in production.

## 3. Build and test

Install the same APK on both phones.

On the first launch, if `/cases` is empty, the app uploads the bundled cases to `/cases`.

After that:
- Device A saves a vehicle status -> `/cases/<caseId>` is updated.
- Device B has a realtime listener on `/cases` and receives the updated dataset.
- The local RepoTrack database is refreshed from the cloud.

In the Firebase Console, Data should look like:

`cases -> <long case id> -> reg / loanAc / modelName / status / ...`

If the Data tab still shows `null` after launching the app, the APK did not reach the database (usually rules, network, or Firebase initialization).
