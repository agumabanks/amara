# Android production inventory

236 Kotlin source files; 41,686 lines. Every file is listed, including files with several or no named types. Nested declarations included. This is a source inventory, not proof of runtime reachability.

File links point to the audited source. `android-inventory.json` adds internal imports, communication markers, and lexical dependency candidates. The report maps verified runtime edges.

| Source file | Lines | Named types (declaration line) | Communication / storage markers |
|---|---:|---|---|
| [MainActivity.kt](../../../app/src/main/kotlin/co/sanaa/agent/MainActivity.kt) | 1612 | MainActivity (41) | CoroutineScope, Dispatchers.IO, Dispatchers.Main, Channel, MethodChannel, contentResolver |
| [actions/AccessibilityActions.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/AccessibilityActions.kt) | 2372 | WhatsAppScreenSnapshot (37), WhatsAppChatContext (52), SokoStudioAd (62), ScreenshotEvidence (69), AccessibilityActions (75), PhoneChatProof (695), SokoEditForm (1404), TransactionScope (2305) | suspendCancellableCoroutine |
| [actions/ActionVerifier.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/ActionVerifier.kt) | 59 | ActionVerifier (8) |  |
| [actions/AmaraAdRenderer.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/AmaraAdRenderer.kt) | 25 | AmaraAdRenderer (8) |  |
| [actions/AmaraCreativeLibrary.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/AmaraCreativeLibrary.kt) | 17 | AmaraCreativeLibrary (7) |  |
| [actions/AmaraMotionScene.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/AmaraMotionScene.kt) | 122 | AmaraMotionScene (8) |  |
| [actions/AmaraVideoEncoder.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/AmaraVideoEncoder.kt) | 121 | AmaraVideoEncoder (9) |  |
| [actions/BoundMediaCleanupPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/BoundMediaCleanupPolicy.kt) | 200 | BoundMediaCleanupPolicy (13), Candidate (18), Snapshot (27) |  |
| [actions/BoundTikTokMedia.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/BoundTikTokMedia.kt) | 80 | BoundTikTokMedia (8), MediaStoreFullException (14) |  |
| [actions/GoldenHierarchy.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/GoldenHierarchy.kt) | 94 | GoldenNode (17), GoldenFixture (26) |  |
| [actions/LocalScreenText.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/LocalScreenText.kt) | 47 | LocalScreenText (14), Line (15) |  |
| [actions/ShortsDeviceSurface.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/ShortsDeviceSurface.kt) | 234 | ShortsDeviceSurface (16) |  |
| [actions/ShortsDispatchGuards.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/ShortsDispatchGuards.kt) | 65 | ShortsDispatchGuards (15) |  |
| [actions/SokoFieldBinding.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/SokoFieldBinding.kt) | 38 | SokoFieldBinding (4), Node (5) |  |
| [actions/SokoParsers.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/SokoParsers.kt) | 209 | SokoInventoryItem (3), SokoInventoryScan (12), SokoBooking (20), SokoBookingsScan (21), SokoBookingParser (23), SokoServiceListing (36), SokoServicesScan (43), SokoAlert (51), SokoAlertsScan (52), SokoAlertParser (54), SokoBuyerService (76), SokoBuyerServicesScan (85), SokoBuyerServiceParser (93), SokoServiceParser (120), SokoInventoryParser (158) |  |
| [actions/TargetBoundVerifiers.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TargetBoundVerifiers.kt) | 391 | PublicationSurfaces (7), PublicationSurfaceRule (39), MessageNodeFacts (61), SendVerificationLogic (76), ChatPreState (158), SendObservation (163), TargetBoundVerifiers (179), SokoSaveVerification (358), ReopenObservation (362) |  |
| [actions/TikTokCommentReplySurface.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokCommentReplySurface.kt) | 66 | TikTokCommentReplySurface (11) |  |
| [actions/TikTokComposerChecks.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokComposerChecks.kt) | 10 | TikTokComposerChecks (3) |  |
| [actions/TikTokExportControlWait.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokExportControlWait.kt) | 20 | TikTokExportControlWait (4) |  |
| [actions/TikTokFinishedExport.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokFinishedExport.kt) | 68 | TikTokFinishedExport (13) | contentResolver |
| [actions/TikTokImageSizing.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokImageSizing.kt) | 15 | TikTokImageSizing (4) |  |
| [actions/TikTokImportWait.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokImportWait.kt) | 27 | TikTokImportWait (6) |  |
| [actions/TikTokPhotoSelection.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokPhotoSelection.kt) | 20 | TikTokPhotoSelection (4) |  |
| [actions/TikTokProfileReturn.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokProfileReturn.kt) | 15 | TikTokProfileReturn (4) |  |
| [actions/TikTokPublicationChecks.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokPublicationChecks.kt) | 16 | TikTokPublicationChecks (5) |  |
| [actions/TikTokShareIntent.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokShareIntent.kt) | 18 | TikTokShareIntent (8) |  |
| [actions/TikTokSocialControls.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokSocialControls.kt) | 19 | TikTokSocialControls (4) |  |
| [actions/TikTokSocialSurface.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokSocialSurface.kt) | 252 | TikTokSocialSurface (15), Post (17) |  |
| [actions/TikTokSocialText.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokSocialText.kt) | 30 | TikTokSocialText (4) |  |
| [actions/TikTokSoundSelection.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokSoundSelection.kt) | 324 | TikTokSoundSelection (3), Bounds (12), Node (19), Frame (38), Row (58) |  |
| [actions/UiProgressBudget.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/UiProgressBudget.kt) | 21 | UiProgressBudget (4) |  |
| [actions/WhatsAppGroupNavigation.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/WhatsAppGroupNavigation.kt) | 14 | WhatsAppGroupNavigation (4) |  |
| [actions/WhatsAppPickerSearch.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/WhatsAppPickerSearch.kt) | 18 | WhatsAppPickerSearch (4) |  |
| [actions/WhatsAppTargetMatching.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/WhatsAppTargetMatching.kt) | 62 | WhatsAppTargetMatching (4), WhatsAppOriginText (39) |  |
| [actions/WorkflowDeviceSurface.kt](../../../app/src/main/kotlin/co/sanaa/agent/actions/WorkflowDeviceSurface.kt) | 25 | WorkflowDeviceSurface (10) |  |
| [api/ApiModels.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/ApiModels.kt) | 24 | SokoListing (5), SokoMessage (20), ModuleResult (22), VerificationResult (24) |  |
| [api/BackendDns.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/BackendDns.kt) | 38 | BackendDns (12) |  |
| [api/BackendSync.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/BackendSync.kt) | 239 | BackendSync (28) | Mutex, contentResolver, suspendCancellableCoroutine |
| [api/CancellableExchange.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/CancellableExchange.kt) | 27 |  | suspendCancellableCoroutine |
| [api/GroqClient.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/GroqClient.kt) | 423 | GroqClient (35), WireOutcome (215), Reply (216), Failed (223), EnvelopeResult (334), Content (335), EnvelopeMalformed (336), EmptyContent (337), MalformedModelResponse (407) | CoroutineScope, Dispatchers.IO, Dispatchers.Main, Channel, MethodChannel |
| [api/ModelGateway.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/ModelGateway.kt) | 539 | ModelFailureKind (18), ModelResponseException (45), MalformedModelResponse (63), FailureDispositions (79), TerminalOutcomes (91), BrainFailureFinalizer (105), BreakerState (177), CircuitBreaker (185), StrictJson (237), Result (239), Ok (240), Bad (241), ModelGateway (321), AttemptResult (335), Success (336), Failure (337), CallContext (341), RepairDirective (349), ProviderRequestId (457) |  |
| [api/ModelSchemas.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/ModelSchemas.kt) | 402 | FieldType (7), ElementSchema (16), ConditionalRequirement (25), ModelSchema (43), ModelSchemas (178) |  |
| [api/SokoApiClient.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/SokoApiClient.kt) | 143 | SokoApiClient (18) | Dispatchers.IO |
| [api/SokoRateLimited.kt](../../../app/src/main/kotlin/co/sanaa/agent/api/SokoRateLimited.kt) | 16 | SokoRateLimited (7) |  |
| [certification/Certification.kt](../../../app/src/main/kotlin/co/sanaa/agent/certification/Certification.kt) | 68 | RunRecord (7), CertificationMetrics (21), CertificationEvaluator (33) |  |
| [core/AgentRuntime.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/AgentRuntime.kt) | 778 | AgentRuntime (57) | CoroutineScope, SupervisorJob, Dispatchers.IO, Channel |
| [core/AmaraMemory.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/AmaraMemory.kt) | 2378 | MemoryChatMessage (11), MemoryAction (12), FollowUpCandidate (13), TaskJournalSummary (14), TaskJournalStepSummary (22), TaskJournalReceipt (23), ApprovalRequest (31), RecurringTaskRecord (42), BusinessFindingRecord (51), FailureRecord (64), BrainFailureRecord (83), AmaraMemory (101), BudgetSpendRow (739), EnforcementRow (740), BudgetReservationRow (825), CommercialEventRow (1272), OpportunityRow (1287), WorkflowRunRow (1462), ArtifactRevisionRow (1474) | SQLiteOpenHelper |
| [core/AmaraSettings.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/AmaraSettings.kt) | 244 | AmaraSettings (12), TikTokInterval (20) | Channel, MethodChannel |
| [core/ApprovalCommandParser.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ApprovalCommandParser.kt) | 39 | ApprovalCommand (3), ApprovalCommandParser (11) |  |
| [core/AutonomyController.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/AutonomyController.kt) | 1201 | PlannedStep (11), StepOutcome (19), AutonomyController (22), DeterministicRecovery (1086), AutonomyPlanGuard (1163), AutonomyRecoveryPolicy (1190) |  |
| [core/BackendReadiness.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/BackendReadiness.kt) | 34 | BackendReadiness (12) | Dispatchers.IO |
| [core/BusinessChannelPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/BusinessChannelPolicy.kt) | 15 | BusinessChannelPolicy (4) | Channel |
| [core/BusinessOperatingBrief.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/BusinessOperatingBrief.kt) | 15 | BusinessOperatingBrief (4) |  |
| [core/CapabilityIds.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CapabilityIds.kt) | 82 | CapabilityIds (8) |  |
| [core/ChatStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ChatStore.kt) | 554 | ChatStore (21), ChatMessage (554) | SQLiteOpenHelper |
| [core/CommandExecutor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CommandExecutor.kt) | 31 | CommandResult (5), CommandExecutor (24) |  |
| [core/CommandScheduleParser.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CommandScheduleParser.kt) | 105 | RecurrenceKind (10), ParsedSchedule (12), CommandScheduleParser (26), ScheduleCalculator (65), ScheduleCodec (87) |  |
| [core/CommitmentStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CommitmentStore.kt) | 350 | CommitmentStore (24), Confirmation (313), Commitment (323) | SQLiteOpenHelper |
| [core/ContactDirectory.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ContactDirectory.kt) | 315 | DirectoryEntry (7), Operation (42), Permission (43), EntrySource (44), Ambiguity (45), Classification (46), CommercialConsent (47), Normalizer (50), ContactQuery (71), Resolution (79), Unique (80), Ambiguous (81), NotFound (82), DispatchDecision (86), Allowed (87), Refused (88), ContactDirectory (105), ContactDirectoryProvider (313) |  |
| [core/ContactDirectoryStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ContactDirectoryStore.kt) | 448 | ContactDirectoryStore (15) | SQLiteOpenHelper |
| [core/ContactPermissions.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ContactPermissions.kt) | 140 | ContactPermission (3), ContactAccess (11), ContactPermissions (20), ContactPermissionsGrant (135) |  |
| [core/CredentialGuard.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CredentialGuard.kt) | 65 | CredentialGuard (9), Inspection (11) |  |
| [core/CredentialVault.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/CredentialVault.kt) | 484 | CredentialResult (16), Stored (17), Rotated (18), Invalidated (19), Failed (22), ValidationFailed (23), NotFound (24), CredentialRetrieval (32), Secret (34), NotConfigured (37), Locked (44), Incomplete (53), ScopeDenied (56), CredentialStatus (60), CredentialMeta (66), CredentialVault (102), CredentialValidationState (347), SokoCredentialGate (372), SokoCredentialAuditor (404), SecretCodec (410), KeystoreKeyMissingException (424), AndroidKeystoreCodec (426) |  |
| [core/DeviceActivityMonitor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/DeviceActivityMonitor.kt) | 219 | DeviceActivityMonitor (10), AvailabilityBlocker (47), DeviceAvailability (52), DeviceAvailabilityGuard (66) |  |
| [core/DeviceSurfaceBounds.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/DeviceSurfaceBounds.kt) | 7 | DeviceSurfaceBounds (4) |  |
| [core/EvaluationJournal.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/EvaluationJournal.kt) | 81 | EvaluationJournal (8) |  |
| [core/ForegroundRecoveryPlanner.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ForegroundRecoveryPlanner.kt) | 51 | ForegroundObservation (9), RecoveryStep (18), ForegroundRecoveryPlanner (35) |  |
| [core/GroupAdCommand.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/GroupAdCommand.kt) | 8 | GroupAdCommand (4) |  |
| [core/HumanPacing.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/HumanPacing.kt) | 20 | InteractionKind (5), HumanPacing (7) |  |
| [core/ManagerCommandThread.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ManagerCommandThread.kt) | 37 | ManagerCommandThread (8) |  |
| [core/ManagerConsultations.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ManagerConsultations.kt) | 36 | ManagerConsultations (7) |  |
| [core/ModuleActivityStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ModuleActivityStore.kt) | 536 | ModuleActivityStore (19), Receipt (445) | SQLiteOpenHelper |
| [core/ModuleStateStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ModuleStateStore.kt) | 15 | ModuleStateStore (5) |  |
| [core/NativeBridge.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/NativeBridge.kt) | 7 | NativeBridge (3) |  |
| [core/OwnerPower.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/OwnerPower.kt) | 12 | OwnerPower (6) |  |
| [core/OwnerTaskOutcomeReport.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/OwnerTaskOutcomeReport.kt) | 23 | OwnerTaskOutcomeReport (4) |  |
| [core/PhoneContracts.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/PhoneContracts.kt) | 779 | ActionRisk (3), Initiator (17), ApprovalRequirement (39), TargetRule (41), IdempotencyStrategy (48), VerifierKind (55), SideEffectRetryPolicy (62), RecoveryEligibility (67), ProtectedScreenBehavior (73), TelemetryHandling (75), CapabilitySpec (82), CapabilityCatalog (266), PhoneCapability (689), PhoneCapabilityRegistry (697), ActionAuthorization (712), ActionPolicy (719), ProtectedScreenKind (758), ProtectedScreen (760), ProtectedScreenClassifier (762) |  |
| [core/QuietHoursPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/QuietHoursPolicy.kt) | 17 | QuietHoursPolicy (5) |  |
| [core/RecoveryExperience.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/RecoveryExperience.kt) | 26 | RecoveryExperience (7) |  |
| [core/Redactor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/Redactor.kt) | 86 | Redactor (10) |  |
| [core/RequiresTransaction.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/RequiresTransaction.kt) | 11 | RequiresTransaction (11) |  |
| [core/RuntimeStatusBus.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/RuntimeStatusBus.kt) | 160 | RuntimePhase (9), WorkStatus (14), OverlayChipState (33), RuntimeStatusBus (56) |  |
| [core/RuntimeStatusSnapshot.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/RuntimeStatusSnapshot.kt) | 161 | RuntimeStatusSnapshot (20), RuntimeStatusRegistry (59), RuntimeStatusRefresher (113) | CoroutineScope, SupervisorJob, Dispatchers.IO |
| [core/ScreenController.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ScreenController.kt) | 82 | ScreenController (9) |  |
| [core/SecretScrubber.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SecretScrubber.kt) | 123 | SecretScrubber (15) |  |
| [core/SecureConfig.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SecureConfig.kt) | 319 | SecureConfig (8) |  |
| [core/ShopSessionRecovery.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/ShopSessionRecovery.kt) | 21 | ShopSessionRecovery (4) |  |
| [core/SideEffectTransaction.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SideEffectTransaction.kt) | 420 | SideEffectState (11), ContentHashing (52), VerificationContract (69), VerificationEvidence (82), SideEffectTransaction (103), ActResult (121), SideEffectOutcome (129), Verified (130), Failed (131), Uncertain (132), DuplicateBlocked (133), Rejected (134), SideEffectRunner (145), SideEffectLedger (402) |  |
| [core/SokoSalesReview.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SokoSalesReview.kt) | 32 | SokoSalesReview (6) |  |
| [core/SokoSharedFolder.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SokoSharedFolder.kt) | 56 | SokoSharedFolder (8) | contentResolver |
| [core/SokoTerminalBridge.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SokoTerminalBridge.kt) | 28 | SokoTerminalBridge (7) | contentResolver |
| [core/SqlExt.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SqlExt.kt) | 26 |  |  |
| [core/SystemPromptBuilder.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/SystemPromptBuilder.kt) | 43 | BusinessContext (5), SystemPromptBuilder (15) |  |
| [core/TaskQueue.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/TaskQueue.kt) | 12 | TaskQueue (6) | Mutex |
| [core/TelemetryPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/TelemetryPolicy.kt) | 21 | TelemetryPolicy (8), ExportDecision (10) |  |
| [core/TerminalShopIdentity.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/TerminalShopIdentity.kt) | 75 | TerminalShopIdentity (11) | contentResolver |
| [core/TrustedData.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/TrustedData.kt) | 169 | ContentOrigin (13), TrustedContent (23), InjectionFinding (57), PromptInjectionGuard (72), SecurityFindingLog (154) |  |
| [core/TypedSchema.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/TypedSchema.kt) | 104 | SchemaFieldType (8), SchemaField (10), TypedSchema (12) |  |
| [core/WorkUnlockActivity.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/WorkUnlockActivity.kt) | 56 | WorkUnlockActivity (15) |  |
| [core/artifacts/ArtifactDelivery.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/artifacts/ArtifactDelivery.kt) | 38 | ArtifactDelivery (15) |  |
| [core/artifacts/ArtifactEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/artifacts/ArtifactEngine.kt) | 714 | ArtifactFormat (13), ArtifactSection (15), ChartImageSpec (23), SpreadsheetSpec (50), ArtifactSpec (62), RubricResult (149), ArtifactRubric (161), ArtifactStore (322), StoredRevision (328), InMemoryArtifactStore (339), ContentDigest (367), ArtifactRenderer (377), SimplePdfWriter (415), Line (427), PptxWriter (497), SlideContent (609), PngWriter (621), SimpleChartRenderer (684) |  |
| [core/artifacts/SqliteArtifactStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/artifacts/SqliteArtifactStore.kt) | 53 | SqliteArtifactStore (16) |  |
| [core/commerce/CommercialPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/CommercialPolicy.kt) | 166 | CommercialPolicy (14), PolicyVerdict (162), Allowed (163), Blocked (164) | Channel |
| [core/commerce/DailyCommercialCycle.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/DailyCommercialCycle.kt) | 471 | DailyCommercialCycle (28), HealthSignals (38), BusinessSnapshot (45), InboundInquiry (55), PendingFollowUp (56), DayPlan (59), RankedCandidate (69), BlockedCandidate (74), EndOfDayResult (284) | Channel |
| [core/commerce/DailyCommercialLoop.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/DailyCommercialLoop.kt) | 289 | ExperimentSpec (16), ChangeDimension (34), OwnerPolicy (37), DailyCommercialPlanner (94), OpportunitySignal (102), PlannedAction (125), AuthorizedCandidate (129), NeedsApproval (139), ReadOnlyWork (142), DailyPlan (145), DailyStatus (276), WeeklyStatus (284) | Channel |
| [core/commerce/ExperimentEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/ExperimentEngine.kt) | 215 | ExperimentEngine (10), LaunchSpec (15), LaunchResult (59), Running (60), Refused (61) | Channel |
| [core/commerce/OpportunityRanker.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/OpportunityRanker.kt) | 125 | OpportunityRanker (9), RankingInputs (12), Candidate (37), ValueBasis (43), Eligibility (91), Eligible (92), Ineligible (93) |  |
| [core/commerce/OutreachGuard.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/OutreachGuard.kt) | 126 | OutreachGuard (16), Verdict (23), Allow (24), Block (25), SuppressAndBlock (26), EscalationKind (88) |  |
| [core/commerce/RevenueDashboard.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/RevenueDashboard.kt) | 144 | RevenueDashboard (13) |  |
| [core/commerce/RevenueIngestion.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/RevenueIngestion.kt) | 237 | RevenueIngestion (19), IngestionResult (25), Recorded (26), Refused (27) |  |
| [core/commerce/RevenueMetricEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/RevenueMetricEngine.kt) | 396 | AttributionType (6), RevenueMetricEngine (27), Admission (34), Accepted (35), Refused (36), ContactKind (39), AttributionOutcome (262), ProfitResult (318), Known (319), Unknown (320), Components (323) |  |
| [core/commerce/RevenueModel.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/RevenueModel.kt) | 887 | FunnelStage (15), RevenueGoal (41), GoalKind (50), Opportunity (53), FunnelTransition (65), QualifiedInquiry (77), SaleEvidenceRecord (89), SaleEvidenceKind (100), SaleState (101), CostEntry (104), CostComponent (112), AttributionLabel (118), RevenueAttribution (121), RevenueStore (137), CampaignTouch (141), DeliveryObservation (150), ExperimentRow (633), ExperimentSample (660), CommercialActionRow (693), ContactConsent (784) | Channel |
| [core/commerce/RevenueOperatorRuntime.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/commerce/RevenueOperatorRuntime.kt) | 136 | RevenueOperatorRuntime (24) | Channel |
| [core/context/ContextLoader.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/context/ContextLoader.kt) | 68 | ContextLoader (14) |  |
| [core/growth/GrowthStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/growth/GrowthStore.kt) | 100 | GrowthStore (11), Promotion (19) | SQLiteOpenHelper |
| [core/growth/MarketGrowthReview.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/growth/MarketGrowthReview.kt) | 92 | MarketGrowthReview (11) |  |
| [core/knowledge/ConnectivityMonitor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/knowledge/ConnectivityMonitor.kt) | 147 | ConnectivityMonitor (25), ConnectivityState (29), NetworkState (31), ConnectivityInfo (142) | callbackFlow |
| [core/knowledge/DeviceSelfKnowledge.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/knowledge/DeviceSelfKnowledge.kt) | 186 | DeviceSelfKnowledge (21), DeviceInfo (26) | contentResolver |
| [core/knowledge/Knowledge.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/knowledge/Knowledge.kt) | 88 | ClaimKind (7), SourcedClaim (13), Conflict (30), KnowledgeBase (36), ScopedRetrieval (80) |  |
| [core/knowledge/LearningLoop.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/knowledge/LearningLoop.kt) | 607 | LearningDatabase (23), LearningLoop (115), Sample (287), LearnedPattern (577), SkillPerformance (585), ActionStats (593), RoutineSuggestion (599) | SQLiteOpenHelper |
| [core/market/JijiScraper.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/JijiScraper.kt) | 314 | JijiScraper (13), ScrapedListing (24) |  |
| [core/market/JumiaOfferParser.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/JumiaOfferParser.kt) | 15 | JumiaOfferParser (4), Offer (5) |  |
| [core/market/JumiaScraper.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/JumiaScraper.kt) | 171 | JumiaScraper (19), CaptureResult (24) |  |
| [core/market/MarketAnalyzer.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/MarketAnalyzer.kt) | 381 | MarketAnalyzer (9), CategoryAnalysis (132), SellerInfo (144), CompetitivePosition (151), MarketOpportunity (375) |  |
| [core/market/MarketDatabase.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/MarketDatabase.kt) | 123 | MarketDatabase (11) | SQLiteOpenHelper |
| [core/market/MarketEvidence.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/market/MarketEvidence.kt) | 17 | MarketEvidence (4) |  |
| [core/memory/BoundedMemory.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/memory/BoundedMemory.kt) | 112 | BoundedMemory (12) |  |
| [core/memory/MemoryBackupManager.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/memory/MemoryBackupManager.kt) | 43 | MemoryBackupManager (10), Result (42) |  |
| [core/memory/MemorySnapshotCodec.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/memory/MemorySnapshotCodec.kt) | 45 | MemorySnapshotCodec (10) |  |
| [core/mode/ModeManager.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/mode/ModeManager.kt) | 71 | AmaraMode (7), ModeManager (57) |  |
| [core/shorts/ShortsAudioNormalizer.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsAudioNormalizer.kt) | 126 | ShortsAudioNormalizer (13) |  |
| [core/shorts/ShortsCadence.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsCadence.kt) | 43 | ShortsCadence (11) |  |
| [core/shorts/ShortsMediaInspector.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsMediaInspector.kt) | 36 | ShortsMediaInspector (8), Tracks (9) |  |
| [core/shorts/ShortsMediaPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsMediaPolicy.kt) | 42 | ShortsMediaPolicy (4), Evidence (12) | Channel |
| [core/shorts/ShortsPublisher.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsPublisher.kt) | 116 | ShortsPublisher (10) | Channel |
| [core/shorts/ShortsQueue.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsQueue.kt) | 88 | ShortsQueue (10) | SQLiteOpenHelper |
| [core/shorts/ShortsSettings.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsSettings.kt) | 49 | ShortsSettings (5) | Channel |
| [core/shorts/ShortsWorkSource.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/shorts/ShortsWorkSource.kt) | 40 | ShortsWorkSource (6) |  |
| [core/skills/SkillLoader.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/skills/SkillLoader.kt) | 175 | SkillLoader (13), SelfImprovingSkill (81), SkillAnalytics (139) |  |
| [core/social/TikTokCommentFallback.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/social/TikTokCommentFallback.kt) | 40 | TikTokCommentFallback (9), Decision (10) |  |
| [core/social/TikTokProfileIdentity.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/social/TikTokProfileIdentity.kt) | 23 | TikTokProfileIdentity (4) |  |
| [core/social/TikTokSocialPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/social/TikTokSocialPolicy.kt) | 17 | TikTokSocialPolicy (5) |  |
| [core/social/TikTokSocialStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/social/TikTokSocialStore.kt) | 147 | TikTokSocialStore (11), Reconciliation (69) | SQLiteOpenHelper |
| [core/soul/SoulLoader.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/soul/SoulLoader.kt) | 80 | SoulLoader (13) |  |
| [core/work/AgentEventOutbox.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/AgentEventOutbox.kt) | 199 | AgentEventOutbox (14) | SQLiteOpenHelper |
| [core/work/AmaraWorkLoop.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/AmaraWorkLoop.kt) | 560 | WakeReason (11), WhatsAppNotification (12), ScheduledAlarm (13), DailyCommercialCycle (14), NetworkRestored (15), BatteryCharging (16), ExternalEvent (17), ExecutionSession (23), AmaraWorkLoop (42), WorkReport (67), LoopState (75), RecoveryDecision (556), Drop (557), Requeue (558), Escalate (559) | CoroutineScope, Channel |
| [core/work/BatteryWorkHold.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/BatteryWorkHold.kt) | 23 | BatteryWorkHold (6) |  |
| [core/work/BroadcastKeys.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/BroadcastKeys.kt) | 17 | BroadcastKeys (6) |  |
| [core/work/InboundWorkProposer.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/InboundWorkProposer.kt) | 102 | InboundWorkProposer (10) |  |
| [core/work/LearningOutcomePolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/LearningOutcomePolicy.kt) | 12 | LearningOutcomePolicy (3) |  |
| [core/work/ManagerReportOutbox.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/ManagerReportOutbox.kt) | 28 | ManagerReportOutbox (7) |  |
| [core/work/ManagerReportWork.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/ManagerReportWork.kt) | 34 | ManagerReportWork (6) |  |
| [core/work/NightlyDoctorCleanup.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/NightlyDoctorCleanup.kt) | 94 | NightlyDoctorResult (11), NightlyDoctorCleanup (20) | Mutex |
| [core/work/PhoneTimeBudgeter.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/PhoneTimeBudgeter.kt) | 241 | OwnerPresenceMonitor (17), OwnerPresence (22), PhoneTimeBudgeter (117), SessionGrant (130) |  |
| [core/work/PromotionRotationPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/PromotionRotationPolicy.kt) | 26 | PromotionHistoryWindow (5), PromotionRotationPolicy (8) |  |
| [core/work/RecoveryHealth.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/RecoveryHealth.kt) | 28 | RecoveryHealth (7) |  |
| [core/work/SafetyGovernor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/SafetyGovernor.kt) | 363 | SafetyGovernor (12), GovernorState (53), BreakerVerdict (55) | SQLiteOpenHelper |
| [core/work/SpendReservations.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/SpendReservations.kt) | 130 | SpendReservations (19), Reservation (20), MemorySpendReservations (37), State (39), Row (41), DurableSpendReservations (93) |  |
| [core/work/TikTokCadence.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/TikTokCadence.kt) | 51 | TikTokCadence (6) |  |
| [core/work/TikTokCommunityWork.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/TikTokCommunityWork.kt) | 22 | TikTokCommunityWork (6) |  |
| [core/work/TikTokStoryWork.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/TikTokStoryWork.kt) | 18 | TikTokStoryWork (6) |  |
| [core/work/WorkBlockers.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkBlockers.kt) | 171 | WorkBlockers (12), GroupPromotionEvidence (13) |  |
| [core/work/WorkContract.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkContract.kt) | 238 | WorkContract (12), DataClassification (58), FollowUp (60), ApprovalPolicy (66), WorkflowRun (72), RunPhase (85), OccurrenceState (87), ResumableWorkflowEngine (94), NextAction (117), WorkflowStore (120), StepDispatch (134), Execute (136), UncertainCrashWindow (138), NothingToDo (139), DurableWorkflowCoordinator (148), SqliteWorkflowStore (198) |  |
| [core/work/WorkExecutor.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkExecutor.kt) | 1338 | WorkExecutorDependencies (20), WorkExecutor (31), SokoWorkDiscovery (1306) | Channel |
| [core/work/WorkModels.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkModels.kt) | 121 | Domain (8), WorkKind (13), RiskTier (31), Capability (36), WorkItem (41), WorkResult (61), WorkStatus (73), FailureInfo (78), FailureClass (88), WorkSource (94), WorldSnapshot (103), ThermalState (121) |  |
| [core/work/WorkQueue.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkQueue.kt) | 777 | WorkQueue (16), OfferResult (77), MediaCleanupReference (235) | Channel, SQLiteOpenHelper |
| [core/work/WorkScheduler.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkScheduler.kt) | 148 | WorkScheduler (7), OrderResult (9), Ordered (10), CyclicDependency (11), SpendMeter (73), BudgetMeter (80), Entry (82), DurableBudgetMeter (118) |  |
| [core/work/WorkScorer.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/WorkScorer.kt) | 156 | WorkScorer (12), ScoringContext (151) |  |
| [core/work/sources/JijiWorkSource.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/sources/JijiWorkSource.kt) | 84 | JijiWorkSource (12) |  |
| [core/work/sources/MeetingReminderSource.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/sources/MeetingReminderSource.kt) | 42 | MeetingReminderSource (9) |  |
| [core/work/sources/WhatsAppGroupSource.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/sources/WhatsAppGroupSource.kt) | 39 | GroupDestination (7), GroupDestinationBinding (10), WhatsAppGroupSource (16) |  |
| [core/work/sources/WorkSources.kt](../../../app/src/main/kotlin/co/sanaa/agent/core/work/sources/WorkSources.kt) | 278 | WhatsAppFollowUpSource (10), SokoWorkSource (55), TikTokWorkSource (103), InternalSource (173) |  |
| [integrations/Connector.kt](../../../app/src/main/kotlin/co/sanaa/agent/integrations/Connector.kt) | 224 | ConnectorDomain (6), ConnectorSpec (8), ConnectorResult (27), Ok (28), Denied (29), RateLimited (30), TimedOut (31), Saturated (38), Failed (39), ConnectorExecutionService (52), Connector (96), ConnectorGrant (106), RevocationLedger (147), InMemoryRevocationLedger (152), RateLimitedConnector (168), ConnectorDeadlineExceeded (222), ExecutorSaturated (223) |  |
| [integrations/ConnectorGrants.kt](../../../app/src/main/kotlin/co/sanaa/agent/integrations/ConnectorGrants.kt) | 47 | ConnectorGrants (10) |  |
| [integrations/DurableRevocationLedger.kt](../../../app/src/main/kotlin/co/sanaa/agent/integrations/DurableRevocationLedger.kt) | 16 | DurableRevocationLedger (13) |  |
| [modules/AdHeadline.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AdHeadline.kt) | 47 | AdHeadlineUnavailable (3), AdHeadline (6) |  |
| [modules/AdHeadlinePlanner.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AdHeadlinePlanner.kt) | 34 | AdHeadlinePlanner (11) |  |
| [modules/AdOfferingPreparation.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AdOfferingPreparation.kt) | 27 | AdOfferingPreparation (6), Prepared (7) |  |
| [modules/AgentHealthMonitor.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AgentHealthMonitor.kt) | 250 | AgentHealthMonitor (19) | Mutex |
| [modules/AmaraAdSpec.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AmaraAdSpec.kt) | 55 | AmaraAdSpec (8) |  |
| [modules/AudienceAdCopy.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/AudienceAdCopy.kt) | 34 | AudienceAdCopy (7), Angle (8) |  |
| [modules/ConversationEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ConversationEngine.kt) | 308 | ConversationEngine (24) |  |
| [modules/ConversationKnowledge.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ConversationKnowledge.kt) | 35 | ConversationKnowledge (11) | SQLiteOpenHelper |
| [modules/ConversationReplyPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ConversationReplyPolicy.kt) | 33 | ConversationReplyPolicy (6) |  |
| [modules/FollowUpEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/FollowUpEngine.kt) | 221 | FollowUpEngine (18), ModelCall (198), Success (199), Failure (200) |  |
| [modules/GroupPromotionContent.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/GroupPromotionContent.kt) | 30 | GroupPromotionContent (7) |  |
| [modules/GroupRecoveryPolicy.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/GroupRecoveryPolicy.kt) | 7 | GroupRecoveryPolicy (4) |  |
| [modules/HealthAlertDelivery.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/HealthAlertDelivery.kt) | 18 | HealthAlertDelivery (7) |  |
| [modules/HealthIssueHistory.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/HealthIssueHistory.kt) | 36 | HealthIssueHistory (8) |  |
| [modules/HumanConversationEngine.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/HumanConversationEngine.kt) | 523 | ConversationStage (22), HumanConversationEngine (35), ReplyResult (516), HandedOff (517), NoReplyNeeded (518), SendBurst (519), AlreadyAnswered (520), Escalate (521), Failed (522) |  |
| [modules/ListingIntelligenceModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ListingIntelligenceModule.kt) | 148 | ListingIntelligenceModule (34) |  |
| [modules/ManagerOrderMonitor.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ManagerOrderMonitor.kt) | 33 | ManagerOrderMonitor (9) |  |
| [modules/MorningBroadcastModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/MorningBroadcastModule.kt) | 298 | BroadcastInitiators (26), BroadcastLegState (32), BroadcastLeg (34), MorningBroadcastModule (38), ModelCall (203), Success (204), Failure (205), Overall (228) |  |
| [modules/ServiceListingChecklist.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ServiceListingChecklist.kt) | 23 | ServiceListingChecklist (6) |  |
| [modules/ShopLocationHashtags.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/ShopLocationHashtags.kt) | 14 | ShopLocationHashtags (4) |  |
| [modules/SokoCatalogModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoCatalogModule.kt) | 148 | SokoCatalogModule (11), SyncResult (17) |  |
| [modules/SokoEditModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoEditModule.kt) | 156 | SokoEditResult (18), SokoEditModule (26) |  |
| [modules/SokoFullIntelligence.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoFullIntelligence.kt) | 140 | SokoSectionReport (10), SokoShopReport (17), SokoFullIntelligence (22) |  |
| [modules/SokoIntelligenceModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoIntelligenceModule.kt) | 266 | SokoIntelligenceResult (15), SokoIntelligenceModule (23) |  |
| [modules/SokoInventoryModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoInventoryModule.kt) | 61 | SokoInventoryResult (8), SokoInventoryModule (16) |  |
| [modules/SokoStudioSharingModule.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/SokoStudioSharingModule.kt) | 169 | StudioShareResult (19), SokoStudioSharingModule (28) |  |
| [modules/TikTokCommentNotifications.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokCommentNotifications.kt) | 92 | TikTokCommentNotifications (13), Comment (15), Route (16), TikTokCommentInbox (52) | SQLiteOpenHelper |
| [modules/TikTokCommunityObservation.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokCommunityObservation.kt) | 33 | TikTokCommunityObservation (8) |  |
| [modules/TikTokNotificationReview.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokNotificationReview.kt) | 69 | TikTokNotificationReview (9) |  |
| [modules/TikTokProductContent.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokProductContent.kt) | 59 | TikTokProductContent (7), EligibleContent (15) |  |
| [modules/TikTokSkill.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokSkill.kt) | 170 | TikTokContent (14), TikTokAnalytics (21), TikTokSkill (29) |  |
| [modules/TikTokSocialCycle.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokSocialCycle.kt) | 156 | TikTokSocialCycle (10) |  |
| [modules/TikTokStoryConfirmation.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/TikTokStoryConfirmation.kt) | 13 | TikTokStoryConfirmation (4) |  |
| [modules/VisualListingIntelligence.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/VisualListingIntelligence.kt) | 131 | VisualListingAssessment (12), VisualAssessmentGuard (21), InspectionResult (31), Verified (32), Blocked (33), Failed (34), VisualListingIntelligence (37) |  |
| [modules/WhatsAppCommerce.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppCommerce.kt) | 59 | WhatsAppCommerce (7) |  |
| [modules/WhatsAppCommerceAssistant.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppCommerceAssistant.kt) | 44 | WhatsAppCommerceAssistant (6) |  |
| [modules/WhatsAppConversationRoutes.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppConversationRoutes.kt) | 28 | WhatsAppConversationRoutes (8), Route (9) |  |
| [modules/WhatsAppFollowUpIdentity.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppFollowUpIdentity.kt) | 15 | WhatsAppFollowUpIdentity (6) |  |
| [modules/WhatsAppGroupSettings.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppGroupSettings.kt) | 141 | WhatsAppGroupSettings (8) |  |
| [modules/WhatsAppInbound.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppInbound.kt) | 87 | WhatsAppInbound (6), WhatsAppNotificationParser (20) |  |
| [modules/WhatsAppReplyFallback.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppReplyFallback.kt) | 29 | WhatsAppReplyFallback (7) |  |
| [modules/WhatsAppReplyStore.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppReplyStore.kt) | 20 | WhatsAppReplyStore (9) | SQLiteOpenHelper |
| [modules/WhatsAppTone.kt](../../../app/src/main/kotlin/co/sanaa/agent/modules/WhatsAppTone.kt) | 21 | WhatsAppTone (6) |  |
| [notifications/NotificationReporter.kt](../../../app/src/main/kotlin/co/sanaa/agent/notifications/NotificationReporter.kt) | 51 | NotificationReporter (12), Priority (13) | Channel |
| [overlay/OverlayService.kt](../../../app/src/main/kotlin/co/sanaa/agent/overlay/OverlayService.kt) | 589 | OverlayService (38) |  |
| [permissions/PermissionManager.kt](../../../app/src/main/kotlin/co/sanaa/agent/permissions/PermissionManager.kt) | 75 | PermissionManager (19) | contentResolver |
| [permissions/SelfHealingPermissionManager.kt](../../../app/src/main/kotlin/co/sanaa/agent/permissions/SelfHealingPermissionManager.kt) | 301 | PermissionDiagnosis (15), PermissionStatus (23), SelfHealingPermissionManager (29) | contentResolver |
| [receivers/BootReceiver.kt](../../../app/src/main/kotlin/co/sanaa/agent/receivers/BootReceiver.kt) | 64 | BootReceiver (17) | BroadcastReceiver |
| [receivers/ProofOfConceptReceiver.kt](../../../app/src/main/kotlin/co/sanaa/agent/receivers/ProofOfConceptReceiver.kt) | 753 | ProofOfConceptReceiver (22) | CoroutineScope, Dispatchers.IO, BroadcastReceiver |
| [receivers/TikTokTestReceiver.kt](../../../app/src/main/kotlin/co/sanaa/agent/receivers/TikTokTestReceiver.kt) | 39 | TikTokTestReceiver (19) | BroadcastReceiver |
| [services/AccessibilityAgentService.kt](../../../app/src/main/kotlin/co/sanaa/agent/services/AccessibilityAgentService.kt) | 97 | AccessibilityAgentService (14) | CoroutineScope, SupervisorJob, Dispatchers.IO |
| [services/AgentNotificationListenerService.kt](../../../app/src/main/kotlin/co/sanaa/agent/services/AgentNotificationListenerService.kt) | 100 | AgentNotificationListenerService (14) | CoroutineScope, SupervisorJob, Dispatchers.IO |
| [services/AgentService.kt](../../../app/src/main/kotlin/co/sanaa/agent/services/AgentService.kt) | 274 | AgentService (36) | CoroutineScope, SupervisorJob, Dispatchers.IO, Channel |
| [services/TikTokTestService.kt](../../../app/src/main/kotlin/co/sanaa/agent/services/TikTokTestService.kt) | 95 | TikTokTestService (23) | CoroutineScope, SupervisorJob, Dispatchers.IO, Channel |
| [workers/AgentWorkers.kt](../../../app/src/main/kotlin/co/sanaa/agent/workers/AgentWorkers.kt) | 230 | AgentWorker (19), MorningBroadcastWorker (28), ConversationPollWorker (35), ListingIntelligenceWorker (41), OwnerCommandWorker (48), ScheduledCommandWorker (66), FollowUpWorker (90), MeetingReminderWakeWorker (96), HealthWorker (104), NightlyDoctorWorker (113), ReadOnlyShopAuditWorker (123), ConfigSyncWorker (132), AgentWorkScheduler (141) | Dispatchers.IO |
| [workers/CommercialCycleWorker.kt](../../../app/src/main/kotlin/co/sanaa/agent/workers/CommercialCycleWorker.kt) | 162 | CommercialCycleWorker (14), CommercialPhase (20), CommercialCycleRunner (58) | Channel |
| [workers/ProactiveWorkers.kt](../../../app/src/main/kotlin/co/sanaa/agent/workers/ProactiveWorkers.kt) | 39 | WorkLoopWakeWorker (13), ProactiveFollowUpWorker (26), DailyBriefingWorker (31), AmaraWorkPulseWorker (36) |  |
| [workers/TikTokGrowthWorker.kt](../../../app/src/main/kotlin/co/sanaa/agent/workers/TikTokGrowthWorker.kt) | 36 | TikTokGrowthWorker (13) |  |
| [workflows/DepartmentWorkflows.kt](../../../app/src/main/kotlin/co/sanaa/agent/workflows/DepartmentWorkflows.kt) | 531 | DepartmentWorkflow (11), StepKind (27), GraphStep (30), WorkflowRegistry (49), ScenarioResult (355), WorkflowSimulator (369) |  |
| [workflows/TransactionRoutedEffects.kt](../../../app/src/main/kotlin/co/sanaa/agent/workflows/TransactionRoutedEffects.kt) | 296 | SurfaceVerifiers (22), CommercialOutreachPreflight (75), TransactionRoutedEffects (80), ChatSendKind (247) |  |
| [workflows/WorkflowExecutor.kt](../../../app/src/main/kotlin/co/sanaa/agent/workflows/WorkflowExecutor.kt) | 645 | DepartmentWorkflowExecutor (41), Outcome (55), Completed (56), ParkedForOwnerDecision (63), RefusedByEnforcement (64), EnforcementRefused (67), StepOutcome (250), RunState (267), TypedWorkflowInputs (489), WorkflowEvidence (546), ContractScopedEvidence (551), WorkflowApprovals (561), WorkflowEffectRouter (585), ExecutedEffect (597), ApprovalPendingException (607), AmaraApprovalGateway (610) |  |
