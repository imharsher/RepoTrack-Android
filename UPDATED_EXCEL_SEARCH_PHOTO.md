# RepoTrack Update — Excel Columns, Fast Search, Visit Photos

- Bundled case data refreshed from `RepoTrack_Data(1).xlsx`.
- Imported columns now include Customer, Loan Account Number, Loan Amount, EMI Amount, Amount Due, Outstanding Principal, Bucket, Product, Model Name, Registration Number, Chassis Number, Engine Number, Portfolio Name, Mobile Number, Address, Repossession Status, Repossession Date, Last Follow Up Data, Next Follow Up Data, and Remarks.
- Existing tracking fields are preserved during migration where available.
- Loan/Registration quick search now runs off the UI thread and cancels stale searches to keep typing responsive.
- Visit Photos: take a camera photo or choose an image from the gallery from Case Details or Vehicle Tracking. Photos are stored in the app's private `visit_photos` directory and listed on the case.
- Schema version bumped to 4 so an existing installation can merge the refreshed Excel fields into its local data.

Build with:
`gradlew :app:assembleDebug`
