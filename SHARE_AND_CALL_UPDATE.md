# RepoTrack V4 - Share & Call Update

## Case sharing format
The Share Case action now uses:

Respected sir,
Loan No: <loan>
Customer Name: <customer>
Branch: <branch or ->
Vehicle No: <registration>
Model/Maker: <model name or maker>
Chassis No: <chassis>
Engine No: <engine>

## Calling
Search results now include **CALL CUSTOMER**. It opens the phone dialer using the case's `mobile` (or `mobileNumber`) field. It uses `ACTION_DIAL`, so the app does not request the CALL_PHONE permission.

## Build
The source was updated and packaged. Gradle could not be executed in this environment because the Gradle distribution is not cached and network access is unavailable.
