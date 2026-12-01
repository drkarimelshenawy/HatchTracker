# Operational QA checkpoints
The foundation build, lint, unit tests, independent XLSX reader and signed QA-package inspection passed on d6890c05 (runs 46635806145 and 46635796730). Runtime QA 46633829904 built instrumentation packages but failed during emulator startup; no Android runtime pass is claimed.

To conserve Actions minutes, foundation CI now runs once per relevant PR update (documentation-only changes excluded), with manual dispatch available. Isolated emulator QA is manual-only until boot failure evidence is available and the runner environment can be validated. Do not launch redundant builds for the same source. Re-run runtime QA at a meaningful checkpoint, not every small commit. Neither pipeline is removed.

HatchTracker AppCore is pilot-only and requires the actual project-specific Firebase Android configuration, approved signer, tested Firestore rules and owner activation. No production policy, notification or deployment is authorized by this document.

Final physical-device QA remains necessary: visual screens, camera, real SAF/Drive including independent cloud readback, restore on a second device and AppCore live operations. Final signing and all three acceptance reviews remain open.
