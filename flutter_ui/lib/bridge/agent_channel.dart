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
  bool get ready =>
      accessibility &&
      battery &&
      overlay &&
      notificationAccess &&
      notifications;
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

  static Future<List<Map<String, dynamic>>> promoteCatalog() async =>
      ((await _channel.invokeMethod<List<dynamic>>('promoteCatalog')) ?? const [])
          .map((row) => Map<String, dynamic>.from(row as Map))
          .toList(growable: false);
  static Future<List<Map<String, dynamic>>> promoteTargets() async =>
      ((await _channel.invokeMethod<List<dynamic>>('promoteTargets')) ?? const [])
          .map((row) => Map<String, dynamic>.from(row as Map))
          .toList(growable: false);
  static Future<List<Map<String, dynamic>>> promoteCampaigns() async =>
      ((await _channel.invokeMethod<List<dynamic>>('promoteCampaigns')) ?? const [])
          .map((row) => Map<String, dynamic>.from(row as Map))
          .toList(growable: false);
  static Future<Map<String, dynamic>> createPromoteCampaign(
    Map<String, dynamic> campaign,
  ) async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('createPromoteCampaign', campaign) ??
            const {},
      );
  static Future<Map<String, dynamic>> updatePromoteDraft(
    Map<String, dynamic> draft,
  ) async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('updatePromoteDraft', draft) ??
            const {},
      );

  static Future<Map<String, dynamic>> previewPromoteDraft({
    required String id,
    required int revision,
    required int index,
  }) async => Map<String, dynamic>.from(
    await _channel.invokeMethod<Map>('previewPromoteDraft', {
          'id': id,
          'revision': revision,
          'index': index,
        }) ??
        const {},
  );

  static Future<Map<String, dynamic>> setPromoteCampaignStatus({
    required String id,
    required String status,
    required int revision,
  }) async =>
      Map<String, dynamic>.from(
        await _channel.invokeMethod<Map>('setPromoteCampaignStatus', {
              'id': id,
              'status': status,
              'revision': revision,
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

  static final _snapshots = <String, Map<String, dynamic>>{};
  static final _snapshotReads = <String, Future<Map<String, dynamic>>>{};
  static Map<String, dynamic> cachedSnapshot(String name) =>
      Map<String, dynamic>.unmodifiable(_snapshots[name] ?? const {});

  static Future<Map<String, dynamic>> _readSnapshot(String name) {
    if (_snapshotReads[name] case final pending?) return pending;
    final request = _channel
        .invokeMethod<Map<dynamic, dynamic>>(name)
        .timeout(const Duration(seconds: 10))
        .then((value) {
          final snapshot = Map<String, dynamic>.from(value ?? const {});
          _snapshots[name] = snapshot;
          return snapshot;
        })
        .whenComplete(() {
          _snapshotReads.remove(name);
        });
    _snapshotReads[name] = request;
    return request;
  }

  static Future<Map<String, dynamic>> missionControl() =>
      _readSnapshot('missionControl');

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

  static Future<Map<String, dynamic>?> pickAttachment() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'pickAttachment',
      ))?.cast<String, dynamic>();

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
      await _channel.invokeMethod<Map<dynamic, dynamic>>('revenueDashboard')
          as Map<String, dynamic>?;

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

  // ---- Amara Settings ----

  static final Map<String, dynamic> _settingsCache = {};
  static final Map<String, int> _settingVersions = {};
  static int _settingsVersion = 0;
  static Map<String, dynamic> get cachedAmaraSettings =>
      Map<String, dynamic>.unmodifiable(_settingsCache);

  static Future<Map<String, dynamic>> amaraSettings({
    bool includeDetails = true,
  }) async {
    final version = _settingsVersion;
    final values =
        (await _channel.invokeMethod<Map<dynamic, dynamic>>('amaraSettings', {
          'includeDetails': includeDetails,
        }))?.cast<String, dynamic>() ??
        const <String, dynamic>{};
    for (final entry in values.entries) {
      if ((_settingVersions[entry.key] ?? 0) <= version) {
        _settingsCache[entry.key] = entry.value;
      }
    }
    return cachedAmaraSettings;
  }

  static Future<Map<String, dynamic>> checkAppUpdate() async =>
      (await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'checkAppUpdate',
      ))?.cast<String, dynamic>() ??
      const {'status': 'unavailable', 'message': 'No update result'};

  static Future<bool> openAppUpdate(String url) async =>
      await _channel.invokeMethod<bool>('openAppUpdate', {'url': url}) ?? false;

  static Future<bool> setAmaraSetting(String key, dynamic value) async {
    final saved =
        await _channel.invokeMethod<bool>('setAmaraSetting', {
          'key': key,
          'value': value,
        }) ??
        false;
    if (saved) {
      _settingVersions[key] = ++_settingsVersion;
      _settingsCache[key] = value;
    }
    return saved;
  }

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

  static Future<Map<String, dynamic>> marketDashboard() =>
      _readSnapshot('marketDashboard');

  static Future<Map<String, dynamic>> autonomousDashboard() =>
      _readSnapshot('autonomousDashboard');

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
