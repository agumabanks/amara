import 'package:flutter/services.dart';
import 'dart:convert';

class PermissionState {
  const PermissionState({
    required this.accessibility,
    required this.battery,
    required this.overlay,
    required this.notificationAccess,
    required this.notifications,
  });
  factory PermissionState.fromMap(Map<dynamic, dynamic> map) => PermissionState(
    accessibility: map['accessibility'] == true,
    battery: map['battery'] == true,
    overlay: map['overlay'] == true,
    notificationAccess: map['notificationAccess'] == true,
    notifications: map['notifications'] == true,
  );
  final bool accessibility, battery, overlay, notificationAccess, notifications;
  // Phone control is essential. Device-specific background and notification
  // features improve operation but must not prevent first-time setup.
  bool get ready => accessibility;
}

class CapabilityLabel {
  const CapabilityLabel({
    required this.id,
    required this.label,
    required this.description,
    required this.risk,
    required this.externalSideEffect,
    required this.requiresFreshApproval,
    required this.uiExposed,
  });
  factory CapabilityLabel.fromMap(Map<dynamic, dynamic> map) => CapabilityLabel(
    id: map['id']?.toString() ?? '',
    label: map['label']?.toString() ?? '',
    description: map['description']?.toString() ?? '',
    risk: map['risk']?.toString() ?? '',
    externalSideEffect: map['externalSideEffect'] == true,
    requiresFreshApproval: map['requiresFreshApproval'] == true,
    uiExposed: map['uiExposed'] == true,
  );
  final String id, label, description, risk;
  final bool externalSideEffect, requiresFreshApproval, uiExposed;
}

class CommitmentSummary {
  const CommitmentSummary({
    required this.id,
    required this.phase,
    required this.stepIndex,
    required this.decisionQuestion,
  });
  factory CommitmentSummary.fromMap(Map<dynamic, dynamic> map) =>
      CommitmentSummary(
        id: map['id']?.toString() ?? '',
        phase: map['phase']?.toString() ?? '',
        stepIndex: (map['stepIndex'] as num?)?.toInt() ?? 0,
        decisionQuestion: map['decisionQuestion']?.toString() ?? '',
      );
  final String id, phase, decisionQuestion;
  final int stepIndex;
}

class AgentChannel {
  static Future<Map<String,dynamic>> businessDraftPracticeStatus(String id,int revision) async {
    final raw=await _channel.invokeMethod<String>('businessDraftPracticeStatus',{'businessId':id,'revision':revision});
    return Map<String,dynamic>.from(jsonDecode(raw!) as Map);
  }
  static Future<Map<String,dynamic>> allowBusinessDraftPractice(String id,int revision) async {
    final raw=await _channel.invokeMethod<String>('allowBusinessDraftPractice',{'businessId':id,'revision':revision});
    return Map<String,dynamic>.from(jsonDecode(raw!) as Map);
  }
  static Future<void> revokeBusinessDraftPractice(String id) async {
    final raw=await _channel.invokeMethod<String>('revokeBusinessDraftPractice',{'businessId':id});
    if((jsonDecode(raw!) as Map)['revoked']!=true)throw StateError('Practice recording stop was not confirmed');
  }
  static Future<List<Map<String,dynamic>>> businessMarketingDraftHistory(String id,int revision) async {
    final raw=await _channel.invokeMethod<String>('businessMarketingDraftHistory',{'businessId':id,'revision':revision});
    final rows=(jsonDecode(raw!) as Map)['drafts'] as List;
    return rows.map((row)=>Map<String,dynamic>.from(row as Map)).toList();
  }
  static Future<Map<String, dynamic>> businessMarketingStatus(String id, int revision) async {
    final raw=await _channel.invokeMethod<String>('businessMarketingStatus', {'businessId':id,'revision':revision});
    return Map<String,dynamic>.from(jsonDecode(raw!) as Map);
  }
  static Future<Map<String, dynamic>> allowBusinessMarketingDrafts(String id, int revision, int days) async {
    final raw=await _channel.invokeMethod<String>('allowBusinessMarketingDrafts', {'businessId':id,'revision':revision,'validDays':days});
    return Map<String,dynamic>.from(jsonDecode(raw!) as Map);
  }
  static Future<void> revokeBusinessMarketingDrafts(String id) async {
    final raw=await _channel.invokeMethod<String>('revokeBusinessMarketingDrafts', {'businessId':id});
    if((jsonDecode(raw!) as Map)['revoked']!=true)throw StateError('Consent revocation was not acknowledged');
  }
  static Future<Map<String,dynamic>> generateBusinessMarketingDraft(String id,int revision,String channel,String language) async {
    final raw=await _channel.invokeMethod<String>('generateBusinessMarketingDraft',
      {'businessId':id,'revision':revision,'channel':channel,'language':language});
    return Map<String,dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<void> viewYouTubePolicyEvidence() async {
    final result = await _channel.invokeMethod<Map<dynamic, dynamic>>('viewYouTubePolicyEvidence');
    if (result?['viewerRequested'] != true || result?['policyReleased'] != false) {
      throw StateError('Policy evidence viewer was not requested');
    }
  }

  static Future<void> reviewYouTubePolicy(String channel) async {
    final result = await _channel.invokeMethod<Map<dynamic, dynamic>>(
      'reviewYouTubePolicy', {'channel': channel, 'noRestrictionsConfirmed': true},
    );
    if (result?['reviewRecorded'] != true || result?['parkedJobsReleased'] != false) {
      throw StateError('YouTube policy review was not recorded');
    }
  }

  static Future<Map<String, dynamic>> reviewBusinessFacts(
    String businessId,
    int revision,
    int validDays,
  ) async {
    final raw = await _channel.invokeMethod<String>('reviewBusinessFacts', {
      'businessId': businessId,
      'revision': revision,
      'validDays': validDays,
    });
    return Map<String, dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<Map<String, dynamic>> businessDraftKnowledge(
    String businessId,
    int revision,
  ) async {
    final raw = await _channel.invokeMethod<String>('businessDraftKnowledge', {
      'businessId': businessId,
      'revision': revision,
    });
    return Map<String, dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<Map<String, dynamic>> deleteBusinessProfile(
    String businessId,
    int revision,
  ) async {
    final result = await _channel.invokeMethod<Map<dynamic, dynamic>>(
      'deleteBusinessProfile',
      {'businessId': businessId, 'revision': revision},
    );
    if (result == null) throw StateError('Deletion was not acknowledged');
    return Map<String, dynamic>.from(result);
  }

  static Future<Map<String, dynamic>> importTerminalBusinessProfile() async {
    final raw = await _channel.invokeMethod<String>(
      'importTerminalBusinessProfile',
    );
    return Map<String, dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<List<Map<String, dynamic>>> businessChannelInventory() async {
    final rows = await _channel.invokeMethod<List<dynamic>>(
      'businessChannelInventory',
    );
    if (rows == null) throw StateError('Channel inventory unavailable');
    return rows.map((row) => Map<String, dynamic>.from(row as Map)).toList();
  }

  static Future<Map<String,dynamic>> proposeLearningInvestigation() async => Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('proposeLearningInvestigation'))!) as Map);
  static Future<Map<String,dynamic>> learningInvestigationHistory() async => Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('learningInvestigationHistory'))!) as Map);

  static Future<Map<String,dynamic>> learningReviewStatus() async => Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('learningReviewStatus'))!) as Map);
  static Future<Map<String,dynamic>> allowReceiptLearning() async => Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('allowReceiptLearning'))!) as Map);
  static Future<Map<String,dynamic>> stopReceiptLearning() async => Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('stopReceiptLearning'))!) as Map);

  static Future<Map<String, dynamic>> businessIntakePreview(String businessId, int revision) async {
    final raw = await _channel.invokeMethod<String>('businessIntakePreview', {'businessId': businessId, 'revision': revision});
    return Map<String, dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<List<Map<String, dynamic>>> businessProfiles() async {
    final raw = await _channel.invokeMethod<String>('businessProfiles');
    return (jsonDecode(raw ?? '[]') as List)
        .map((item) => Map<String, dynamic>.from(item as Map))
        .toList();
  }

  static Future<Map<String, dynamic>> saveBusinessProfile(
    Map<String, dynamic> profile,
  ) async {
    final raw = await _channel.invokeMethod<String>('saveBusinessProfile', {
      'profile': jsonEncode(profile),
      'expectedRevision': profile['revision'] ?? 0,
    });
    return Map<String, dynamic>.from(jsonDecode(raw!) as Map);
  }

  static Future<bool> chooseSokoSharedFolder() async =>
      await _channel.invokeMethod<bool>('chooseSokoSharedFolder') ?? false;
  static Future<int> exportSokoSharedMedia() async =>
      await _channel.invokeMethod<int>('exportSokoSharedMedia') ?? 0;

  AgentChannel._();
  static const _channel = MethodChannel('com.sanaa.agent/core');
  static Future<PermissionState> permissionStatus() async =>
      PermissionState.fromMap(
        await _channel.invokeMethod<Map<dynamic, dynamic>>(
              'permissionStatus',
            ) ??
            const {},
      );
  static Future<String> restScreen() async =>
      await _channel.invokeMethod<String>('restScreen') ?? 'unconfirmed';

  static Future<Map<String, bool>> capabilityHealth() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'capabilityHealth',
      ))?.map((key, value) => MapEntry(key.toString(), value == true)) ??
      const {};
  static Future<List<CapabilityLabel>> capabilityCatalog() async =>
      ((await _channel.invokeMethod<List<dynamic>>('capabilityCatalog')) ??
              const [])
          .map((raw) => CapabilityLabel.fromMap(raw as Map<dynamic, dynamic>))
          .toList(growable: false);

  static Future<List<CapabilityLabel>> exposedCapabilities() async =>
      (await capabilityCatalog())
          .where((c) => c.uiExposed)
          .toList(growable: false);

  static Future<List<CommitmentSummary>> activeCommitments() async =>
      ((await _channel.invokeMethod<List<dynamic>>('activeCommitments')) ??
              const [])
          .map((raw) => CommitmentSummary.fromMap(raw as Map<dynamic, dynamic>))
          .toList(growable: false);

  static Future<List<Map<String, dynamic>>> meetingCommitments() async =>
      ((await _channel.invokeMethod<List<dynamic>>('meetingCommitments')) ??
              const [])
          .map((raw) => Map<String, dynamic>.from(raw as Map))
          .toList(growable: false);

  static Future<bool> cancelMeetingCommitment(String id) async =>
      await _channel.invokeMethod<bool>('cancelMeetingCommitment', {
        'id': id,
      }) ??
      false;

  static Future<bool> confirmMeetingCommitment({
    required String id,
    required String localDateTime,
    required String timezone,
    required String target,
    required bool remindCustomer,
    required int reminderMinutes,
  }) async =>
      await _channel.invokeMethod<bool>('confirmMeetingCommitment', {
        'id': id,
        'localDateTime': localDateTime,
        'timezone': timezone,
        'target': target,
        'remindCustomer': remindCustomer,
        'reminderMinutes': reminderMinutes,
        'agreementConfirmed': true,
      }) ??
      false;

  static Future<void> openAccessibility() =>
      _channel.invokeMethod('openAccessibility');
  static Future<void> openBattery() => _channel.invokeMethod('openBattery');
  static Future<void> openOverlay() => _channel.invokeMethod('openOverlay');
  static Future<void> openNotificationAccess() =>
      _channel.invokeMethod('openNotifications');
  static Future<void> requestNotifications() =>
      _channel.invokeMethod('requestNotifications');
  static Future<void> requestContactsPermission() =>
      _channel.invokeMethod('requestContactsPermission');
  static Future<void> saveGroqKey(String key) =>
      _channel.invokeMethod('saveGroqKey', {'key': key});
  static Future<bool> storeSokoPin(String pin) async =>
      await _channel.invokeMethod<bool>('storeSokoPin', {'pin': pin}) ?? false;
  static Future<bool> hasGroqKey() async =>
      await _channel.invokeMethod<bool>('hasGroqKey') ?? false;
  static Future<String> testGroq() async =>
      await _channel.invokeMethod<String>('testGroq') ?? 'Connected';
  static Future<bool> startAgent() async =>
      await _channel.invokeMethod<bool>('startAgent') ?? false;
  static Future<Map<String, dynamic>> inspectTerminalShop() async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('inspectTerminalShop') ?? {},
      );

  static Future<List<Map<String, dynamic>>> promoteCatalog({String? scope}) async =>
      ((await _channel.invokeMethod<List<dynamic>>('promoteCatalog', {'scope': scope})) ?? const [])
          .map((row) => Map<String, dynamic>.from(row as Map))
          .toList(growable: false);
  static Future<bool> syncPromoteCampaignProgress(String id) async =>
      await _channel.invokeMethod<bool>('syncPromoteCampaignProgress', {'id': id}) ?? false;

  static Future<List<Map<String, dynamic>>> promoteTargets({String? scope}) async =>
      ((await _channel.invokeMethod<List<dynamic>>('promoteTargets', {'scope': scope})) ?? const [])
          .map((row) => Map<String, dynamic>.from(row as Map))
          .toList(growable: false);
  static Future<({String scope, List<Map<String, dynamic>> campaigns})> promoteOverview() async {
    final row = (await _channel.invokeMapMethod<String, dynamic>(
      'promoteCampaigns', {'includeScope': true},
    ))!;
    return (
      scope: row['scope'] as String,
      campaigns: (row['campaigns'] as List)
          .map((item) => Map<String, dynamic>.from(item as Map))
          .toList(growable: false),
    );
  }
  static Future<Map<String, dynamic>> createPromoteCampaign(
    Map<String, dynamic> campaign,
  ) async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('createPromoteCampaign', campaign) ??
            const {},
      );
  static Future<Map<String, dynamic>> setPromoteCampaignStatus({
    required String id,
    required String status,
    String? reviewKey,
  }) async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('setPromoteCampaignStatus', {
              'id': id,
              'status': status,
              if (status == 'ACTIVE') 'reviewKey': reviewKey,
            }) ??
            const {},
      );

  static Future<String> pairingDeviceId() async =>
      await _channel.invokeMethod<String>('pairingDeviceId') ?? '';
  static Future<bool> pairDevice(String code) async =>
      await _channel.invokeMethod<bool>('pairDevice', {'code': code}) ?? false;

  static Future<bool> setupComplete() async =>
      await _channel.invokeMethod<bool>('setupComplete') ?? false;
  static Future<bool> syncConfig() async =>
      await _channel.invokeMethod<bool>('syncConfig') ?? false;
  static Future<Map<String, dynamic>> agentStatus() async {
    final value = await _channel.invokeMethod<String>('agentStatus') ?? '{}';
    return jsonDecode(value) as Map<String, dynamic>;
  }

  static Future<bool> archivePendingWork(String key) async =>
      await _channel.invokeMethod<bool>('archivePendingWork', {'key': key}) ??
      false;

  static Future<Map<String, dynamic>> submitTask({
    required String command,
    required String contactName,
    required String contactPhone,
    required DateTime runAt,
  }) async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>('submitTask', {
        'command': command,
        'contactName': contactName,
        'contactPhone': contactPhone,
        'runAt': runAt.millisecondsSinceEpoch,
      }))?.cast<String, dynamic>() ??
      const {
        'success': false,
        'status': 'failed',
        'message': 'No result returned',
      };
  static Future<List<Map<String, dynamic>>> chatHistory() async =>
      ((await _channel.invokeMethod<List<dynamic>>('chatHistory')) ?? const [])
          .map((item) => (item as Map).cast<String, dynamic>())
          .toList();

  static Future<Map<String, dynamic>?> latestTaskReceipt() async {
    final value = await _channel.invokeMethod<dynamic>('latestTaskReceipt');
    return value is Map ? value.cast<String, dynamic>() : null;
  }

  static Future<Map<String, dynamic>> autonomyStatus() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'autonomyStatus',
      ))?.cast<String, dynamic>() ??
      const {'phase': 'idle', 'detail': 'Ready for the next thing'};

  static Future<Map<String, dynamic>> operationalHealth() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'operationalHealth',
      ))?.cast<String, dynamic>() ??
      const {'healthy': false, 'blockers': []};

  static Future<Map<String, dynamic>> runOperationalHealth() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'runOperationalHealth',
      ))?.cast<String, dynamic>() ??
      const {'success': false};

  static Future<Map<String, dynamic>> runtimeStatusSnapshot() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'runtimeStatusSnapshot',
      ))?.cast<String, dynamic>() ??
      const {
        'phase': 'idle',
        'detail': 'Ready for the next thing',
        'isReady': false,
      };

  static Future<Map<String, dynamic>> missionControl() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'missionControl',
      ))?.cast<String, dynamic>() ??
      const {'approvals': [], 'findings': [], 'schedules': [], 'settings': {}};

  static Future<bool> setProactiveReadOnlyAudits(bool enabled) async =>
      await _channel.invokeMethod<bool>('setProactiveReadOnlyAudits', {
        'enabled': enabled,
      }) ??
      false;

  static Future<bool> decideApproval(int id, bool approve) async =>
      await _channel.invokeMethod<bool>('decideApproval', {
        'id': id,
        'approve': approve,
      }) ??
      false;

  static Future<bool> setScheduleEnabled(int id, bool enabled) async =>
      await _channel.invokeMethod<bool>('setScheduleEnabled', {
        'id': id,
        'enabled': enabled,
      }) ??
      false;

  static Future<bool> stopCurrentTask() async =>
      await _channel.invokeMethod<bool>('stopCurrentTask') ?? false;

  static Future<List<Map<String, dynamic>>> contactPermissions() async =>
      ((await _channel.invokeMethod<List<dynamic>>('contactPermissions')) ??
              const [])
          .map((item) => (item as Map).cast<String, dynamic>())
          .toList();

  static Future<bool> classifyContact(String id, String classification) async =>
      await _channel.invokeMethod<bool>('classifyContact', {
        'contactId': id,
        'classification': classification,
      }) ??
      false;

  static Future<bool> setContactPermission({
    required String name,
    required String? number,
    required bool isGroup,
    required String permission,
    String? contactId,
  }) async =>
      await _channel.invokeMethod<bool>('setContactPermission', {
        'name': name,
        'number': number,
        'isGroup': isGroup,
        'permission': permission,
        if (contactId != null && contactId.isNotEmpty) 'contactId': contactId,
      }) ??
      false;

  static Future<List<Map<String, dynamic>>> discoverWhatsAppContacts() async =>
      ((await _channel.invokeMethod<List<dynamic>>(
                'discoverWhatsAppContacts',
              )) ??
              const [])
          .map((item) => (item as Map).cast<String, dynamic>())
          .toList();

  static Future<List<Map<String, dynamic>>> discoverAllContacts() async =>
      ((await _channel.invokeMethod<List<dynamic>>('discoverAllContacts')) ??
              const [])
          .map((item) => (item as Map).cast<String, dynamic>())
          .toList();

  static Future<Map<String, int>> setAllContactPermissions(
    String permission,
  ) async =>
      ((await _channel.invokeMethod<Map<dynamic, dynamic>>(
                'setAllContactPermissions',
                {'permission': permission},
              )) ??
              const {})
          .map(
            (key, value) =>
                MapEntry(key.toString(), value is num ? value.toInt() : 0),
          );

  static Future<Map<String, dynamic>?> pickAttachment({
    bool mediaOnly = false,
  }) async => (await _channel.invokeMethod<Map<dynamic, dynamic>>(
    'pickAttachment',
    mediaOnly ? {'mediaOnly': true} : null,
  ))?.cast<String, dynamic>();

  static Future<List<Map<String, dynamic>>> pickCampaignMedia() async {
    final items = await _channel.invokeListMethod<dynamic>('pickAttachment', {
      'mediaOnly': true, 'multiple': true,
    });
    return [for (final item in items ?? []) Map<String, dynamic>.from(item as Map)];
  }

  static Future<Map<String,dynamic>> planPromoteAd(Map<String,dynamic> request) async =>
      (jsonDecode(await _channel.invokeMethod<String>('planPromoteAd', request) ?? '{}') as Map).cast<String,dynamic>();

  static Future<void> openPromoteTerminal() async { await _channel.invokeMethod<bool>('openPromoteTerminal'); }

  static Future<Map<String, dynamic>> promoteMediaInfo(
    String uri, {
    String aspect = 'portrait',
    int design = 0,
    double atSeconds = 0,
    String arrangement = 'single', int assetCount = 1,
  }) async =>
      (await _channel.invokeMapMethod<String, dynamic>('promoteMediaInfo', {
        'uri': uri,
        'aspect': aspect,
        'design': design,
        'atSeconds': atSeconds, 'arrangement': arrangement, 'assetCount': assetCount,
      })) ??
      {};

  static Future<String?> reviewOfferMovie(Map<String, dynamic> recipe) =>
      _channel.invokeMethod<String>('reviewOfferMovie', recipe);

  static Future<String> promoteAssetLibrary() async =>
      (await _channel.invokeMethod<String>('promoteAssetLibrary'))!;

  static Future<Map<String, dynamic>> promoteEditorDrafts() async =>
      (await _channel.invokeMapMethod<String, dynamic>('promoteEditorDrafts'))!;

  static Future<void> savePromoteEditorDraft(Map<String, dynamic> recipe) async {
    await _channel.invokeMethod<bool>('savePromoteEditorDraft', {
      'scope': recipe['scope'],
      'briefId': recipe['briefId'],
      'recipe': jsonEncode(recipe),
    });
  }

  static Future<void> deletePromoteEditorDraft(String scope, String id) async {
    await _channel.invokeMethod<bool>('deletePromoteEditorDraft', {'scope': scope, 'briefId': id});
  }

  static Future<Map<String, dynamic>> promoteUploadContext({String? copyId, String? draftId, String? scope}) async =>
      (await _channel.invokeMapMethod<String, dynamic>(
        'promoteUploadContext', {if (copyId != null) 'copyId': copyId, if (draftId != null) 'draftId': draftId, if (scope != null) 'scope': scope},
      ))!;

  static Future<Uint8List> previewOfferDesign(Map<String, dynamic> recipe) async =>
      (await _channel.invokeMethod<Uint8List>('previewOfferDesign', recipe))!;

  static Future<Map<String, dynamic>> savePromoteAsset(
    Map<String, dynamic> brief,
  ) async => (await _channel.invokeMapMethod<String, dynamic>(
    'savePromoteAsset',
    brief,
  ))!;

  static Future<bool> sendWhatsAppAttachment({
    required String uri,
    required String mimeType,
    required String target,
    required String caption,
  }) async =>
      await _channel.invokeMethod<bool>('sendWhatsAppAttachment', {
        'uri': uri,
        'mimeType': mimeType,
        'target': target,
        'caption': caption,
      }) ??
      false;

  static Future<bool> postWhatsAppMediaStatus({
    required String uri,
    required String mimeType,
    required String caption,
  }) async =>
      await _channel.invokeMethod<bool>('postWhatsAppMediaStatus', {
        'uri': uri,
        'mimeType': mimeType,
        'caption': caption,
      }) ??
      false;

  static Future<List<Map<String, dynamic>>> selfHealingDiagnose() async =>
      ((await _channel.invokeMethod<List<dynamic>>('selfHealingDiagnose')) ??
              const [])
          .map((item) => (item as Map).cast<String, dynamic>())
          .toList();

  static Future<bool> selfHealingFix(String key) async =>
      await _channel.invokeMethod<bool>('selfHealingFix', {'key': key}) ??
      false;

  static Future<bool> selfHealingFixAll() async =>
      await _channel.invokeMethod<bool>('selfHealingFixAll') ?? false;

  static Future<Map<String, dynamic>?> pickContact() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'pickContact',
      ))?.cast<String, dynamic>();

  static Future<Map<String, dynamic>?> pickWhatsAppContact() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'pickWhatsAppContact',
      ))?.cast<String, dynamic>();

  static Future<bool> isAccessibilityBound() async =>
      await _channel.invokeMethod<bool>('isAccessibilityBound') ?? false;

  static Future<Map<String, dynamic>?> revenueDashboard() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'revenueDashboard',
      ))?.cast<String, dynamic>();

  // ---- Owner commerce controls: policy, consent, sales, opt-outs ----

  static Future<String?> commercialPolicyGet() async =>
      await _channel.invokeMethod<String>('commercialPolicyGet');

  static Future<bool> commercialPolicySave(String policyJson) async =>
      await _channel.invokeMethod<bool>('commercialPolicySave', {
        'policyJson': policyJson,
      }) ??
      false;

  static Future<List<Map<String, dynamic>>> consentLedger() async =>
      ((await _channel.invokeMethod<List<dynamic>>('consentLedger')) ??
              const [])
          .map((e) => (e as Map).cast<String, dynamic>())
          .toList();

  static Future<bool> grantContactConsent({
    required String contactKey,
    required String evidenceRef,
    List<String> products = const [],
    List<String> channels = const ['whatsapp'],
    num? expiresAtMs,
  }) async =>
      await _channel.invokeMethod<bool>('grantContactConsent', {
        'contactKey': contactKey,
        'scope': 'outreach',
        'evidenceRef': evidenceRef,
        'products': products,
        'channels': channels,
        if (expiresAtMs != null) 'expiresAtMs': expiresAtMs,
      }) ??
      false;

  static Future<bool> revokeContactConsent(
    String contactKey,
    String reason,
  ) async =>
      await _channel.invokeMethod<bool>('revokeContactConsent', {
        'contactKey': contactKey,
        'reason': reason,
      }) ??
      false;

  static Future<String> confirmSaleByOwner({
    required String saleRef,
    required String contactKey,
    required String productRef,
    required num amountUgx,
  }) async =>
      await _channel.invokeMethod<String>('confirmSaleByOwner', {
        'saleRef': saleRef,
        'contactKey': contactKey,
        'productRef': productRef,
        'amountUgx': amountUgx,
      }) ??
      '';

  static Future<bool> recordCommercialOptOut(
    String contactKey,
    String reason,
  ) async =>
      await _channel.invokeMethod<bool>('recordCommercialOptOut', {
        'contactKey': contactKey,
        'reason': reason,
      }) ??
      false;

  static Future<bool?> adPublishingPaused() =>
      _channel.invokeMethod<bool>('adPublishingPaused');

  static Future<List<Map<String, dynamic>>> adStudioTemplates() async {
    final response = await _channel.invokeMethod<String>('adStudioTemplates');
    return (jsonDecode(response!) as List)
        .map((value) => Map<String, dynamic>.from(value as Map))
        .toList();
  }

  static Future<Map<String, dynamic>> adStudio({bool includeLibrary = true}) async =>
      Map<String, dynamic>.from(
        jsonDecode((await _channel.invokeMethod<String>('adStudio', {'includeLibrary': includeLibrary}))!) as Map,
      );
  static Future<Map<String, dynamic>> saveAdStudio(
    String scope,
    int revision,
    Map<String, dynamic> channels,
  ) async => Map<String, dynamic>.from(
    jsonDecode(
          (await _channel.invokeMethod<String>('saveAdStudio', {
            'scope': scope,
            'revision': revision,
            'channels': channels,
          }))!,
        )
        as Map,
  );
  static Future<List<Map<String, dynamic>>> adStudioCatalogue(
    String scope,
  ) async =>
      (jsonDecode(
                (await _channel.invokeMethod<String>('adStudioCatalogue', {
                  'scope': scope,
                }))!,
              )
              as List)
          .map((e) => Map<String, dynamic>.from(e as Map))
          .toList();
  static Future<Uint8List> adStudioSample(
    String channel,
    String template,
  ) async => (await _channel.invokeMethod<Uint8List>('adStudioSample', {
    'channel': channel,
    'template': template,
  }))!;
  static Future<Map<String, dynamic>> adStudioPreview(
    String scope,
    String channel,
    String template,
    String listingId, {
    Map<String, dynamic>? options,
    int? revision,
  }) async => Map<String, dynamic>.from(
    (await _channel.invokeMethod<Map>('adStudioPreview', {
      'scope': scope,
      'channel': channel,
      'template': template,
      'listingId': listingId,
      if (options != null) 'options': options,
      if (revision != null) 'revision': revision,
    }))!,
  );
  static Future<Uint8List> adStudioThumbnail(String scope, String id) async =>
      (await _channel.invokeMethod<Uint8List>('adStudioThumbnail', {
        'scope': scope,
        'id': id,
      }))!;
  static Future<bool> adStudioOpenArtwork(String scope, String id) async =>
      await _channel.invokeMethod<bool>('adStudioOpenArtwork', {
        'scope': scope,
        'id': id,
      }) ??
      false;

  static Future<bool> adStudioPlayPreview(String scope, String channel, String template, String listingId,
      {Map<String, dynamic>? options, int? revision, String? offerFingerprint}) async =>
      await _channel.invokeMethod<bool>('adStudioPlayPreview', {
        'scope': scope, 'channel': channel, 'template': template, 'listingId': listingId,
        if (options != null) 'options': options,
        if (revision != null) 'revision': revision,
        if (offerFingerprint != null) 'offerFingerprint': offerFingerprint,
      }) ?? false;

  static Future<Map<String, dynamic>> whatsAppAiSettings() async =>
      Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('whatsAppAiSettings'))!) as Map);
  static Future<Map<String, dynamic>> saveWhatsAppAiSettings(Map<String,dynamic> settings) async =>
      Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('saveWhatsAppAiSettings',settings))!) as Map);
  static Future<Map<String, dynamic>> testWhatsAppAi() async =>
      Map<String,dynamic>.from(jsonDecode((await _channel.invokeMethod<String>('testWhatsAppAi'))!) as Map);

  // ---- Amara Settings ----

  static Future<Map<String, dynamic>> whatsAppReplyHealth() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'whatsAppReplyHealth',
      ))?.cast<String, dynamic>() ??
      const {'available': false};

  static Future<Map<String, dynamic>> amaraSettings({
    bool summaryOnly = false,
    bool detailsOnly = false,
    List<String>? detailKeys,
  }) async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'amaraSettings',
        summaryOnly || detailsOnly
            ? {'summaryOnly': summaryOnly, 'detailsOnly': detailsOnly,
                if (detailKeys != null) 'detailKeys': detailKeys}
            : null,
      ))?.cast<String, dynamic>() ??
      const {};

  static Future<Map<String, dynamic>> youtubeManagement() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>('youtubeManagement'))
          ?.cast<String, dynamic>() ??
      const {};

  static Future<Map<String, dynamic>> checkAppUpdate() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'checkAppUpdate',
      ))?.cast<String, dynamic>() ??
      const {'status': 'unavailable', 'message': 'No update result'};

  static Future<bool> openAppUpdate(String url) async =>
      await _channel.invokeMethod<bool>('openAppUpdate', {'url': url}) ?? false;

  static Future<bool> setAmaraSetting(String key, dynamic value) async =>
      await _channel.invokeMethod<bool>('setAmaraSetting', {
        'key': key,
        'value': value,
      }) ??
      false;

  static Future<Map<String, dynamic>> backupMemoryNow() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'backupMemoryNow',
      ))?.cast<String, dynamic>() ??
      const {'success': false, 'message': 'No result'};

  static Future<Map<String, dynamic>> restoreMemoryNow() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'restoreMemoryNow',
      ))?.cast<String, dynamic>() ??
      const {'success': false, 'message': 'No result'};

  static Future<Map<String, dynamic>> runDepartmentWorkflow({
    required String workflowId,
    String target = '',
    num? budgetUgx,
  }) async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'runDepartmentWorkflow',
        {
          'workflowId': workflowId,
          'target': target,
          if (budgetUgx != null) 'budgetUgx': budgetUgx,
        },
      ))?.cast<String, dynamic>() ??
      const {'state': 'failed'};

  static Future<String> marketReport() async =>
      await _channel.invokeMethod<String>('marketReport') ??
      'No market data has been collected yet.';

  static Future<Map<String, dynamic>> marketDashboard({
    bool summaryOnly = false,
  }) async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>('marketDashboard', {
        'summaryOnly': summaryOnly,
      }))?.cast<String, dynamic>() ??
      const {};

  static Future<Map<String, dynamic>> autonomousDashboard({bool overviewOnly = false}) async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'autonomousDashboard', {'overviewOnly': overviewOnly},
      ))?.cast<String, dynamic>() ??
      const {};

  static Future<bool> wakeAutonomousLoop() async =>
      await _channel.invokeMethod<bool>('wakeAutonomousLoop') ?? false;

  static Future<bool> closeWorkReview(String key, String disposition) async =>
      await _channel.invokeMethod<bool>('closeWorkReview', {
        'key': key,
        'disposition': disposition,
      }) ??
      false;

  static Future<void> openAccessibilitySettings() async =>
      await _channel.invokeMethod<void>('openAccessibility');
}
