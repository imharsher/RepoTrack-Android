# RepoTrack V2 – Vehicle Tracking Update

This version keeps the existing RepoTrack dashboard, search, customer details and Excel workflow, and adds a real vehicle-tracking editor.

## New feature
From Customer Details, tap **EDIT VEHICLE TRACKING**.

You can save:
- Repossession Status: Not Repossessed / Repossessed
- Current Vehicle Location: Customer / My Parking / Bank Yard / Other
- Repossession Date (optional)
- Remarks (optional)

The original loan and vehicle identifiers are not edited by this screen.

The saved tracking data is stored locally on the phone and remains after closing/reopening the app.

Search results also show the current repossession/location status.

Excel export now includes a **VEHICLE LOCATION** column. Excel import preserves previously saved tracking information by matching Loan Account Number first and Registration Number second.

## Build
Open the project in Android Studio and use:

`Build > Generate App Bundles or APKs > Generate APKs > Debug APK`

Or from the terminal:

`gradlew.bat assembleDebug`


RepoTrack V4 Phase 1 adds team login, My Cases, assignment, audit metadata, and compact case sharing. See PHASE1_SETUP.md.

## V4.1 UI updates
- Login is now the first screen when no Firebase user is signed in.
- Sign out returns to the login screen.
- CALL CUSTOMER is available on All Cases/search results and uses the customer phone fields.
