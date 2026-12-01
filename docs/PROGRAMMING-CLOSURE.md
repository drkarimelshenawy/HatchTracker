# Programming closure / acceptance handoff
Baseline: a63a09a7 failed Kotlin compilation because WorkspaceUI lacked the verticalScroll import. This batch corrects that exact failure and keeps the updated design.
- Four redesigned primary screens at c86a4fd0 passed Android foundation QA 46642933999.
- Latest UI includes grouped editors, directory dialogs, detail, profile, attachment, onboarding and settings screens.
- Navigation now resets scroll when entering a new editor, detail, attachment or customer-history screen; stable record IDs and filters survive recreation.
- Existing safe Excel import is retained. Selected-folder recovery adds a read-only lookup of the exact HatchTracker.xlsx; refuses nonempty workspace or existing binding, checks destination and revalidates the file before restoring. No new cloud file is created by preview. Attachment tree must still be selected separately; provider readback does not establish cloud upload.
- AppCore 78dc0108 contract and general checks passed, no live Firebase activation.
- No formal final acceptance is asserted until the latest full build succeeds and actual Android visual/Drive/PDF/AppCore/signing checks pass.
- Use docs/DEVICE-ACCEPTANCE.md for field test cases. Do not use real client data or clear a populated app. No APK installation is requested before the consolidated QA checkpoint.
- Runtime workflow now uses a pinned ReactiveCircus emulator runner, bounded evidence collection and required test-case checks; execution remains unverified. Selected-folder confirmation and restore share the binding lock.
- Remaining external gates: emulator boot / inspect screenshots, actual Excel and PDF print appearance, actual Google Drive and second-device restore, AppCore project-specific google-services.json and authorized pilot activation, permanent owner signing. No production deployment or merge.
