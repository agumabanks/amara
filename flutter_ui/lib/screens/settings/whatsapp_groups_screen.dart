import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';
import 'package:flutter/services.dart';
import 'ad_studio_screen.dart';
import 'whatsapp_group_management.dart';

class WhatsAppGroupsScreen extends StatefulWidget {
  const WhatsAppGroupsScreen({super.key});
  @override
  State<WhatsAppGroupsScreen> createState() => _WhatsAppGroupsScreenState();
}

class _WhatsAppGroupsScreenState extends State<WhatsAppGroupsScreen>
    with WidgetsBindingObserver {
  static const channel = MethodChannel('com.sanaa.agent/core');
  List<Map<String, dynamic>> groups = [];
  bool loading = true;
  String? error;
  String filter = 'All';
  String query = '';
  int section = 0;
  final searchController = TextEditingController();
  bool get publishingPaused =>
      groups.any((g) => g['publicationPaused'] == true);
  bool get automationOff => groups.any((g) => g['automationEnabled'] == false);
  bool matchesFilter(Map<String, dynamic> g) =>
      (g['name'] as String? ?? '').toLowerCase().contains(
        query.trim().toLowerCase(),
      ) &&
      (filter == 'All' ||
          (filter == 'Allowed' ? g['promote'] == true : attention(g)));
  bool submitting = false;
  bool refreshing = false;
  Timer? refreshTimer;
  List<Map<String, dynamic>> requestDestinations = [];

  bool reviewDelivery(Map<String, dynamic> g) =>
      g['deliveryReviewRequired'] == true ||
      g['promotionState'] == 'DELIVERY_REVIEW' ||
      const [
        'DISPATCH_UNCERTAIN',
        'VERIFY_PENDING',
        'RECONCILIATION_UNRESOLVED',
      ].contains(g['reasonCode']) ||
      const ['UNCERTAIN', 'VERIFICATION_PENDING'].any(
        (state) =>
            g['lastDispatchState'] == state || g['requestEffectState'] == state,
      );

  bool attention(Map<String, dynamic> g) =>
      reviewDelivery(g) ||
      (g['promote'] == true &&
          (g['paused'] == true ||
              g['promotionsReady'] != true ||
              g['needsRecoveryReview'] == true ||
              g['unsupportedDestination'] == true));

  String stateLabel(Map<String, dynamic> g) {
    if (g['unsupportedDestination'] == true) return 'Not a group destination';
    if (g['promotionState'] == 'DELIVERY_REVIEW' ||
        g['deliveryReviewRequired'] == true)
      return 'Delivery unknown · held';
    if (g['promote'] != true) return 'Promotions off';
    if (g['promotionsReady'] != true) return 'Destination needs review';
    if (reviewDelivery(g)) return 'Check delivery';
    if (g['needsRecoveryReview'] == true) return 'Check group';
    if (g['paused'] == true) return 'Promotions held';
    if (publishingPaused) return 'Waiting for ad publishing to resume';
    if (automationOff) return 'Group automation is off';
    return 'Interval posting enabled';
  }

  String? recoveryGuidance(Map<String, dynamic> group) {
    if (group['needsRecoveryReview'] == true) {
      return 'Four attempts failed. Review the last check, then use “Check exact group” to recheck without sending an ad.';
    }
    if (group['deliveryReviewRequired'] == true) {
      return 'An earlier ad has an unresolved delivery record. Review that result before another ad can be sent.';
    }
    final reason = group['reasonCode']?.toString();
    final dispatch = group['lastDispatchState']?.toString();
    if (reason == 'DEVICE_NOT_READY') {
      if (dispatch == 'NOT_STARTED' ||
          dispatch == 'CANCELLED' ||
          dispatch == 'EXPIRED') {
        return 'No ad was sent. Amara will recheck WhatsApp and the shop session, then resume only after both are verified.';
      }
      return 'WhatsApp or the shop session needs recovery. Amara will verify it before any future ad.';
    }
    if (reason == 'DISPATCH_UNCERTAIN' ||
        reason == 'VERIFY_PENDING' ||
        reason == 'RECONCILIATION_UNRESOLVED' ||
        dispatch == 'UNCERTAIN' ||
        dispatch == 'VERIFICATION_PENDING') {
      return 'Delivery is uncertain. Amara will not resend this ad until the earlier result is reviewed.';
    }
    if (reason == 'POSTING_RESTRICTED') {
      return 'WhatsApp says only group admins can post. An admin must change access before ads can resume.';
    }
    if (reason == 'PERMISSION_OFF') {
      return 'Posting permission is off. Review this group’s permission before ads can resume.';
    }
    if (reason == 'DESTINATION_AMBIGUOUS' ||
        reason == 'DESTINATION_NOT_FOUND') {
      return 'The exact WhatsApp group could not be verified. Review its identity before ads can resume.';
    }
    return null;
  }

  String shortDate(num value) {
    final d = DateTime.fromMillisecondsSinceEpoch(value.toInt()).toLocal();
    return '${d.day}/${d.month} ${d.hour.toString().padLeft(2, '0')}:${d.minute.toString().padLeft(2, '0')}';
  }

  Widget groupStatusSchedule(Map<String, dynamic> g) {
    final minutes = (g['groupStatusMinutes'] as num?)?.toInt() ?? 180;
    final next = (g['statusNextAt'] as num?) ?? 0;
    final last = (g['statusLastAt'] as num?) ?? 0;
    final receipt = switch (g['statusReceipt']) {
      'VERIFIED' => 'Confirmed in WhatsApp',
      'UNCERTAIN' => 'Unconfirmed. This video will not be sent again.',
      'FAILED' || 'CANCELLED' || 'EXPIRED' => 'Stopped before posting',
      'NONE' || null => 'No Group Status attempts yet',
      _ => 'Waiting for evidence',
    };
    final missing = switch (g['statusMissing']) {
      'viewer' => 'WhatsApp did not show a published update in your viewer.',
      'audience' => 'The viewer did not confirm this group as the audience.',
      'caption' => 'The full caption could not be matched.',
      'artwork' => 'The headline, price and brand could not all be confirmed.',
      'draft' => 'A possible draft prevented Amara from checking the viewer.',
      'time' => 'The posting time could not be matched.',
      'upload' => 'WhatsApp did not confirm that the upload finished.',
      _ => '',
    };
    final reference = g['statusReference']?.toString() ?? '';
    final hold = g['statusFolderReady'] != true
        ? 'Select the Soko folder in Settings to use original videos.'
        : g['statusEnabled'] != true
        ? 'Enable WhatsApp groups and Status to post.'
        : g['paused'] == true || g['promotionsReady'] != true
        ? 'Group posting is on hold.'
        : null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const SizedBox(height: 16),
        DropdownButtonFormField<int>(
          key: ValueKey('status-${g['id']}-$minutes'),
          initialValue: minutes,
          isExpanded: true,
          decoration: const InputDecoration(labelText: 'Group Status interval'),
          items: [
            for (final m in [0, 120, 180, 240, 300, 360, 720, 1440])
              DropdownMenuItem(
                value: m,
                child: Text(
                  m == 0
                      ? 'Off'
                      : m == 1440
                      ? 'Daily'
                      : 'Every ${m ~/ 60} hours',
                ),
              ),
          ],
          onChanged: (v) {
            if (v != null) update(g, 'groupStatusMinutes', v);
          },
        ),
        const SizedBox(height: 8),
        if (minutes > 0)
          Text(hold ?? 'Original Soko videos · Up to 10 per 24 hours'),
        Text(
          '${g['statusConfirmed'] ?? 0} confirmed · ${g['statusUnknown'] ?? 0} unconfirmed in 24 hours',
        ),
        Text(last > 0 ? '${shortDate(last)} · $receipt' : receipt),
        if (g['statusReceipt'] == 'UNCERTAIN' && missing.isNotEmpty)
          Text(missing),
        if (reference.isNotEmpty)
          SelectableText(
            'Reference $reference',
            key: PageStorageKey('status-reference-$reference'),
          ),
        if (minutes > 0 && hold == null)
          Text(
            next > DateTime.now().millisecondsSinceEpoch
                ? 'Next eligible at ${shortDate(next)}'
                : 'Waiting for an eligible video and a free device',
          ),
      ],
    );
  }

  String savedEntrySummary(Map<String, dynamic> group) {
    final id = group['id'] as String;
    final suffix = id.length > 8 ? id.substring(id.length - 8) : id;
    final interval = group['intervalMinutes'] as num? ?? 1440;
    final ads = group['promote'] == true
        ? 'Ads every $interval minutes'
        : 'Ads off';
    final source = group['originVerified'] == true
        ? 'Observed in WhatsApp'
        : 'Contact directory';
    return '…$suffix · $source\n$ads';
  }

  Future<void> reviewDuplicate(Map<String, dynamic> group) async {
    final otherId = group['duplicateGroupId'];
    final other = groups.where((row) => row['id'] == otherId).firstOrNull;
    if (other == null || submitting) return;
    final keep = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Do both entries open ${group['name']}?'),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Compare the entries in WhatsApp. If they are the same conversation, choose the saved interval and rules to keep. Any permission turned off on either entry stays off until you review it.',
              ),
              const SizedBox(height: 12),
              OutlinedButton(
                onPressed: () => Navigator.pop(context, group['id'] as String),
                child: Text('Keep ${savedEntrySummary(group)}'),
              ),
              OutlinedButton(
                onPressed: () => Navigator.pop(context, other['id'] as String),
                child: Text('Keep ${savedEntrySummary(other)}'),
              ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Different chats or unsure'),
          ),
        ],
      ),
    );
    if (keep == null || !mounted) return;
    setState(() => submitting = true);
    var message = 'Group identity saved. Review its permissions and schedule.';
    try {
      final linked = await channel
          .invokeMethod<bool>('confirmSameWhatsAppGroup', {
            'keepId': keep,
            'duplicateId': keep == group['id'] ? otherId : group['id'],
            'name': group['name'],
            'confirmedSameConversation': true,
          });
      if (linked != true)
        message =
            'Identity confirmation could not be saved. Refresh and compare again.';
      await load();
    } on PlatformException catch (error) {
      message = error.message ?? 'Identity confirmation could not be saved.';
    } finally {
      if (mounted) setState(() => submitting = false);
    }
    if (mounted) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(message)));
    }
  }

  Future<void> postAllowed({required bool reset}) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(
          reset
              ? 'Reset and post to allowed groups'
              : 'Post to all allowed groups',
        ),
        content: Text(
          reset
              ? 'Start one fresh promotion for each allowed group, then continue at its saved interval. Older uncertain sends stay unknown and their ads will not be replayed. Groups with unclear identities or no posting access remain held.'
              : 'Start now, posting to each allowed group in turn. Amara rechecks earlier pre-send failures. Unclear identities, uncertain deliveries and posting restrictions stay held.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Start posting'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() {
      submitting = true;
      requestDestinations = [];
    });
    String message;
    try {
      final response = await channel.invokeMapMethod<String, dynamic>(
        'postToAllowedWhatsAppGroups',
        {'reset': reset},
      );
      message = response == null
          ? 'Queueing was not confirmed. Refresh before trying again.'
          : '${response['queued']} queued · ${response['existing']} already queued · ${response['blocked']} need identity review · ${response['held'] ?? 0} on hold · ${response['full']} queue full. Queued is not delivered.';
      if (mounted)
        setState(() {
          requestDestinations = (response?['destinations'] as List? ?? [])
              .map((row) => Map<String, dynamic>.from(row as Map))
              .toList();
        });
      await load();
    } catch (_) {
      message =
          'Could not queue promotions. Check Amara is on and group promotions are enabled.';
    }
    if (!mounted) return;
    setState(() => submitting = false);
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(message)));
  }

  String requestLabel(Map<String, dynamic> group) {
    final status = group['requestStatus'] as String? ?? '';
    final effect = group['requestEffectState'] as String? ?? '';
    if (effect == 'VERIFIED') return 'Delivery verified';
    if (['UNCERTAIN', 'VERIFICATION_PENDING', 'ACTING'].contains(effect)) {
      return 'Delivery unverified · do not resend';
    }
    if (['FAILED', 'CANCELLED', 'EXPIRED'].contains(effect)) {
      return 'Not sent · see group details';
    }
    return switch (status) {
      'PENDING' => 'Promotion queued',
      'IN_FLIGHT' => 'Posting in progress',
      'COMPLETED' => 'Request finished · see group details',
      'NEEDS_REVIEW' => 'Request needs review',
      'OWNER_CLOSED' => 'Request closed',
      _ => status.isEmpty ? '' : 'Request: $status',
    };
  }

  Future<void> retryUnsent(Map<String, dynamic> group) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Retry this unsent request?'),
        content: const Text(
          'The previous request stopped before sending. Amara rechecks the group, shop and permissions before retrying this same request.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Retry request'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() => submitting = true);
    var message =
        'Unsent request queued for another check. Delivery is not confirmed yet.';
    try {
      if (await channel.invokeMethod<bool>(
            'retryUnsentWhatsAppGroupPromotion',
            {'id': group['id']},
          ) !=
          true) {
        throw StateError('Not queued');
      }
      await load();
    } catch (_) {
      message =
          'This request could not be retried. Refresh its delivery result and permissions.';
    } finally {
      if (mounted) setState(() => submitting = false);
    }
    if (mounted)
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    load();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && mounted) {
      // Scheduled work can change a group hold while WhatsApp owns the screen.
      load();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    refreshTimer?.cancel();
    searchController.dispose();
    super.dispose();
  }

  Future<void> load() async {
    if (refreshing) return;
    refreshing = true;
    try {
      final rows =
          await channel.invokeMethod<List<dynamic>>('whatsappGroupSettings') ??
          [];
      if (mounted) {
        setState(() {
          groups = rows
              .map((r) => Map<String, dynamic>.from(r as Map))
              .toList();
          loading = false;
          error = null;
        });
      }
    } catch (_) {
      if (mounted) {
        setState(() {
          error = 'Could not load groups. Try again.';
          loading = false;
        });
      }
    } finally {
      refreshing = false;
      refreshTimer?.cancel();
      if (mounted &&
          groups.any(
            (g) => ['PENDING', 'IN_FLIGHT'].contains(g['requestStatus']),
          )) {
        refreshTimer = Timer(const Duration(seconds: 4), load);
      }
    }
  }

  Future<void> editProfile(
    Map<String, dynamic> group,
    String field,
    String label,
    String hint,
  ) async {
    final controller = TextEditingController(
      text: group[field] as String? ?? '',
    );
    final value = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(label),
        content: TextField(
          controller: controller,
          maxLength: 1000,
          maxLines: 4,
          decoration: InputDecoration(helperText: hint),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, controller.text),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value != null && mounted) await update(group, field, value);
  }

  Future<void> update(
    Map<String, dynamic> group,
    String field,
    dynamic value,
  ) async {
    try {
      await channel.invokeMethod('updateWhatsappGroup', {
        'id': group['id'],
        'field': field,
        'value': value,
      });
      await load();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Setting could not be saved.')),
        );
      }
    }
  }

  Future<void> checkGroup(String id) async {
    String message;
    try {
      final response = await channel.invokeMethod<dynamic>(
        'checkWhatsappGroup',
        {'id': id},
      );
      final status = response is Map ? response['status'] : null;
      message = switch (status) {
        'queued' => 'Read-only group check queued. Refresh for its result.',
        'already_known' =>
          'A check already exists for this group. Refresh for its result.',
        _ => 'Group check was not confirmed. Refresh before trying again.',
      };
    } on PlatformException catch (error) {
      message = switch (error.code) {
        'GROUP_ACCESS' =>
          'Group monitoring permission is required. Review this group’s permissions.',
        'GROUP_AMBIGUOUS' =>
          'Group identity is ambiguous. Review the saved group entry.',
        'GROUP_PAUSED' => 'Amara is paused; the group check was not queued.',
        'QUEUE_FULL' =>
          'Work queue is full; the group check was not queued. Review pending work.',
        _ => 'Group check is unavailable. Refresh and try again.',
      };
    } catch (_) {
      message = 'Group check is unavailable. Refresh and try again.';
    }
    if (!mounted) return;
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> setCustomInterval(Map<String, dynamic> group) async {
    final controller = TextEditingController(
      text: '${group['intervalMinutes'] ?? 1440}',
    );
    final value = await showDialog<int>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Posting interval in minutes'),
        content: TextField(
          controller: controller,
          keyboardType: TextInputType.number,
          decoration: const InputDecoration(
            helperText: '10 to 10080 minutes. Applies to this group only.',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () {
              final minutes = int.tryParse(controller.text.trim());
              if (minutes != null && minutes >= 10 && minutes <= 10080)
                Navigator.pop(context, minutes);
            },
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value != null && mounted) await update(group, 'intervalMinutes', value);
  }

  Future<void> removeGroup(Map<String, dynamic> group) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Remove ${group['name']} from Amara?'),
        content: Text(
          '${savedEntrySummary(group)}\n\nAmara will turn off access for this saved entry and remove it from the list. You will stay in the WhatsApp group.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Remove'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      if (await channel.invokeMethod<bool>('removeWhatsappGroup', {
            'id': group['id'],
          }) !=
          true) {
        throw StateError('Group removal failed');
      }
      await load();
    } catch (_) {
      if (mounted)
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
              'Could not remove this group. Refresh and try again.',
            ),
          ),
        );
    }
  }

  Future<void> previewInvite() async {
    var link = '';
    final value = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Preview WhatsApp invite'),
        content: TextField(
          autofocus: true,
          keyboardType: TextInputType.url,
          decoration: const InputDecoration(labelText: 'Group invite link'),
          onChanged: (text) => link = text.trim(),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, link),
            child: const Text('Open in WhatsApp'),
          ),
        ],
      ),
    );
    if (value == null || !mounted) return;
    final uri = Uri.tryParse(value);
    final code = uri?.pathSegments.firstOrNull ?? '';
    var opened = false;
    if (uri?.scheme == 'https' &&
        uri?.host == 'chat.whatsapp.com' &&
        uri?.pathSegments.length == 1 &&
        RegExp(r'^[A-Za-z0-9_-]{16,64}$').hasMatch(code)) {
      try {
        opened =
            await channel.invokeMethod<bool>('previewWhatsappGroupInvite', {
              'link': 'https://chat.whatsapp.com/$code',
            }) ==
            true;
      } on PlatformException {
        opened = false;
      }
    }
    if (!opened && mounted)
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Could not open the invite. Check the WhatsApp group invite link.',
          ),
        ),
      );
  }

  Future<void> openGroup(String id) async {
    try {
      final opened = await channel.invokeMethod<bool>('openWhatsappGroup', {
        'id': id,
      });
      if (opened != true && mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
              'Couldn’t confirm this group. Check access in Doctor.',
            ),
          ),
        );
      }
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Could not open this group.')),
        );
      }
    }
  }

  Future<void> draftGroupStatus(String id, String name) async {
    var message = '';
    final draft = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Group Status for $name'),
        content: SingleChildScrollView(
          child: TextField(
            maxLines: 5,
            maxLength: 700,
            onChanged: (value) => message = value,
            decoration: const InputDecoration(
              labelText: 'Status text',
              helperText: 'Check the audience and tap Send in WhatsApp.',
              helperMaxLines: 3,
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, message.trim()),
            child: const Text('Prepare draft'),
          ),
        ],
      ),
    );
    if (mounted && draft != null && draft.isNotEmpty) {
      await openGroupStatus(id, name: name, draft: draft);
    }
  }

  Future<void> openGroupStatus(String id, {String? name, String? draft}) async {
    var opened = false;
    try {
      opened =
          await channel.invokeMethod<bool>('openWhatsappGroupStatus', {
            'id': id,
            if (draft != null) 'draft': draft,
            if (draft != null) 'name': name,
          }) ==
          true;
    } on PlatformException {
      opened = false;
    }
    if (!opened && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            draft == null
                ? 'Couldn’t open Group Status for this WhatsApp group.'
                : 'Couldn’t verify the draft. Check WhatsApp before sending.',
          ),
        ),
      );
    }
  }

  Future<void> startFreshCampaign(Map<String, dynamic> group) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Start fresh ads'),
        content: const Text(
          'Older sends remain unverified. Start a new campaign with different ads, keeping old receipts unknown and never retrying them?',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Start fresh'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      await channel.invokeMethod('startFreshWhatsAppGroupCampaign', {
        'id': group['id'],
        'acknowledgeUnknown': true,
      });
      await load();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('Could not start a fresh campaign.')),
        );
      }
    }
  }

  Widget _audienceHeader(BuildContext context) {
    final allowed = groups.where((g) => g['promote'] == true).length;
    final ready = publishingPaused || automationOff
        ? 0
        : groups.where((g) => g['promote'] == true && !attention(g)).length;
    final review = groups.where(reviewDelivery).length;
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Your WhatsApp audience',
            style: Theme.of(
              context,
            ).textTheme.titleLarge?.copyWith(fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 6),
          Wrap(
            spacing: 8,
            runSpacing: 2,
            children: [
              Text(
                '$allowed allowed · ${groups.where(attention).length} need attention',
                style: Theme.of(context).textTheme.labelMedium?.copyWith(
                  color: Theme.of(context).colorScheme.onSurfaceVariant,
                ),
              ),
              Text(
                '$ready ready for their schedule · $review await delivery review',
                style: Theme.of(context).textTheme.labelSmall?.copyWith(
                  color: Theme.of(context).colorScheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    final surface = dark ? const Color(0xFF1C1C1E) : Colors.white;
    final background = dark ? Colors.black : const Color(0xFFF2F2F7);
    final polishedTheme = Theme.of(context).copyWith(
      scaffoldBackgroundColor: background,
      cardTheme: CardThemeData(
        elevation: 0,
        margin: const EdgeInsets.only(bottom: 10),
        color: surface,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
      inputDecorationTheme: Theme.of(context).inputDecorationTheme.copyWith(
        filled: true,
        fillColor: dark ? const Color(0xFF2C2C2E) : const Color(0xFFE5E5EA),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide.none,
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide.none,
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(12),
          borderSide: BorderSide(
            color: Theme.of(context).colorScheme.primary,
            width: 1.5,
          ),
        ),
      ),
    );
    return Theme(
      data: polishedTheme,
      child: Scaffold(
        appBar: AppBar(
          backgroundColor: background,
          elevation: 0,
          scrolledUnderElevation: 0,
          titleSpacing: 20,
          title: const Text(
            'WhatsApp groups',
            style: TextStyle(fontWeight: FontWeight.w700),
          ),
          actions: [
            IconButton(
              tooltip: 'Refresh groups',
              onPressed: load,
              icon: const Icon(Icons.refresh),
            ),
          ],
        ),
        bottomNavigationBar: CupertinoTabBar(
          backgroundColor: surface,
          activeColor: Theme.of(context).colorScheme.primary,
          inactiveColor: dark ? Colors.white60 : Colors.black54,
          currentIndex: section,
          onTap: (value) => setState(() => section = value),
          items: const [
            BottomNavigationBarItem(
              icon: Icon(CupertinoIcons.person_3_fill),
              label: 'Groups',
            ),
            BottomNavigationBarItem(
              icon: Icon(CupertinoIcons.compass),
              label: 'Discover',
            ),
            BottomNavigationBarItem(
              icon: Icon(CupertinoIcons.gear),
              label: 'Settings',
            ),
          ],
        ),
        body: section == 1
            ? WhatsAppGroupDiscoveryPanel(
                onChanged: load,
                onInvite: previewInvite,
                onManage: (name) {
                  setState(() {
                    query = name;
                    searchController.text = name;
                    filter = 'All';
                    section = 0;
                  });
                },
              )
            : section == 2
            ? WhatsAppGroupOptionsPanel(onChanged: load)
            : loading
            ? const Center(child: CircularProgressIndicator())
            : RefreshIndicator(
                onRefresh: load,
                child: ListView(
                  padding: const EdgeInsets.all(16),
                  children: [
                    _audienceHeader(context),
                    if (publishingPaused || automationOff)
                      Card(
                        child: ListTile(
                          leading: const Icon(Icons.pause_circle_outline),
                          title: Text(
                            publishingPaused
                                ? 'Ad publishing is paused'
                                : 'Group automation is off',
                          ),
                          trailing: publishingPaused
                              ? const Icon(Icons.chevron_right)
                              : null,
                          onTap: publishingPaused
                              ? () async {
                                  await Navigator.of(context).push<void>(
                                    MaterialPageRoute(
                                      builder: (_) => const AdStudioScreen(),
                                    ),
                                  );
                                  if (mounted) await load();
                                }
                              : () => setState(() => section = 2),
                          subtitle: Text(
                            publishingPaused
                                ? 'Review the artwork in Ad Studio 360 before resuming promotions.'
                                : 'Open Group settings to review automation and access.',
                          ),
                        ),
                      ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        FilledButton.icon(
                          onPressed:
                              submitting ||
                                  publishingPaused ||
                                  automationOff ||
                                  !groups.any((g) => g['promote'] == true)
                              ? null
                              : () => postAllowed(reset: false),
                          icon: const Icon(CupertinoIcons.paperplane_fill),
                          label: const Text('Post to all allowed groups'),
                        ),
                        TextButton(
                          onPressed:
                              submitting ||
                                  publishingPaused ||
                                  automationOff ||
                                  !groups.any((g) => g['promote'] == true)
                              ? null
                              : () => postAllowed(reset: true),
                          child: const Text('Reset and post now'),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    if (requestDestinations.isNotEmpty)
                      Card(
                        child: Padding(
                          padding: const EdgeInsets.all(12),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Posting request',
                                style: Theme.of(context).textTheme.titleMedium,
                              ),
                              const Text(
                                'Leave the phone idle to let Amara post. Each group’s result updates here.',
                              ),
                              for (final destination in requestDestinations)
                                Builder(
                                  builder: (context) {
                                    final group = groups
                                        .where(
                                          (g) => g['id'] == destination['id'],
                                        )
                                        .firstOrNull;
                                    final admitted = [
                                      'queued',
                                      'pending',
                                    ].contains(destination['state']);
                                    final status = admitted && group != null
                                        ? requestLabel(group)
                                        : '';
                                    final detail =
                                        admitted &&
                                            group != null &&
                                            group['requestStatus'] ==
                                                'COMPLETED' &&
                                            group['requestEffectState'] !=
                                                'VERIFIED'
                                        ? group['requestDetail']?.toString() ??
                                              ''
                                        : '';
                                    return ListTile(
                                      contentPadding: EdgeInsets.zero,
                                      title: Text(
                                        destination['name']?.toString() ??
                                            'Group',
                                      ),
                                      subtitle: Text(
                                        status.isNotEmpty
                                            ? '$status${detail.isNotEmpty ? '\n$detail' : ''}'
                                            : destination['detail']
                                                      ?.toString() ??
                                                  'Review group details',
                                      ),
                                    );
                                  },
                                ),
                            ],
                          ),
                        ),
                      ),
                    TextField(
                      controller: searchController,
                      decoration: const InputDecoration(
                        prefixIcon: Icon(Icons.search),
                        labelText: 'Find a group',
                      ),
                      onChanged: (value) => setState(() => query = value),
                    ),
                    const SizedBox(height: 8),
                    CupertinoSlidingSegmentedControl<String>(
                      groupValue: filter,
                      children: const {
                        'All': Text('All'),
                        'Allowed': Text('Allowed'),
                        'Needs attention': Text('Review'),
                      },
                      onValueChanged: (v) {
                        if (v != null) setState(() => filter = v);
                      },
                    ),
                    const SizedBox(height: 14),
                    if (error != null)
                      Padding(
                        padding: const EdgeInsets.all(12),
                        child: Text(error!),
                      ),
                    if (groups.isEmpty)
                      const Padding(
                        padding: EdgeInsets.all(24),
                        child: Text(
                          'No groups yet. Open Discover to find your WhatsApp groups or add one by name.',
                        ),
                      ),
                    if (groups.isNotEmpty && !groups.any(matchesFilter))
                      const ListTile(
                        title: Text('No matching groups'),
                        subtitle: Text('Change the group name or filter.'),
                      ),
                    ...groups.where(matchesFilter).map((g) {
                      final id = g['id'] as String;
                      final interval =
                          (g['intervalMinutes'] as num?)?.toInt() ?? 1440;
                      final options = <int>{
                        10,
                        15,
                        30,
                        60,
                        120,
                        240,
                        480,
                        1440,
                        10080,
                        interval,
                      }.toList()..sort();
                      return Dismissible(
                        key: ValueKey('group-$id'),
                        direction: DismissDirection.endToStart,
                        background: const Align(
                          alignment: Alignment.centerRight,
                          child: Padding(
                            padding: EdgeInsets.all(16),
                            child: Icon(Icons.delete_outline),
                          ),
                        ),
                        confirmDismiss: (_) async {
                          await removeGroup(g);
                          // The refreshed directory determines whether the row disappears.
                          return false;
                        },
                        child: Card(
                          child: Padding(
                            padding: const EdgeInsets.all(12),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    CircleAvatar(
                                      radius: 21,
                                      backgroundColor: const [
                                        Color(0xff2463A8),
                                        Color(0xff087969),
                                        Color(0xff7850A1),
                                        Color(0xffAE5631),
                                      ][id.hashCode % 4],
                                      child: Text(
                                        (g['name'] as String)
                                            .trim()
                                            .split(RegExp(r'\s+'))
                                            .take(2)
                                            .where((w) => w.isNotEmpty)
                                            .map((w) => w.characters.first)
                                            .join()
                                            .toUpperCase(),
                                        style: const TextStyle(
                                          color: Colors.white,
                                          fontSize: 15,
                                          fontWeight: FontWeight.w600,
                                        ),
                                      ),
                                    ),
                                    const SizedBox(width: 12),
                                    Expanded(
                                      child: Column(
                                        crossAxisAlignment:
                                            CrossAxisAlignment.start,
                                        children: [
                                          Text(
                                            g['name'] as String,
                                            style: Theme.of(context)
                                                .textTheme
                                                .titleMedium
                                                ?.copyWith(
                                                  fontWeight: FontWeight.w700,
                                                ),
                                          ),
                                          const SizedBox(height: 4),
                                          _statusPill(context, stateLabel(g)),
                                        ],
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 8),
                                if (recoveryGuidance(g) case final guidance?)
                                  Padding(
                                    padding: const EdgeInsets.only(top: 6),
                                    child: Text(guidance),
                                  ),
                                if (g['paused'] == true &&
                                    (g['nextRecoveryAt'] as num? ?? 0) > 0)
                                  Text(
                                    (g['nextRecoveryAt'] as num).toInt() <=
                                            DateTime.now()
                                                .millisecondsSinceEpoch
                                        ? 'Read-only recovery check is due.'
                                        : 'Next read-only recovery check: ${shortDate(g['nextRecoveryAt'] as num)}',
                                  ),
                                if ((g['directoryMatchCount'] as num? ?? 1) > 1)
                                  const Text(
                                    'This saved name matches multiple entries. Review the destination before posting.',
                                  ),
                                Text(
                                  (g['lastPromotionAt'] as num? ?? 0) > 0
                                      ? 'Last confirmed delivery: ${shortDate(g['lastPromotionAt'] as num)}'
                                      : 'No confirmed delivery recorded',
                                ),
                                if (g['promote'] == true &&
                                    !attention(g) &&
                                    !publishingPaused &&
                                    !automationOff &&
                                    (g['nextPromotionAt'] as num? ?? 0) > 0)
                                  Text(
                                    'Next scheduled opportunity: ${shortDate(g['nextPromotionAt'] as num)}',
                                  ),
                                if (g['promote'] == true)
                                  Text(
                                    interval == 1440
                                        ? 'Daily'
                                        : interval == 10080
                                        ? 'Weekly'
                                        : interval == 60
                                        ? 'Hourly'
                                        : interval % 60 == 0
                                        ? 'Every ${interval ~/ 60} hours'
                                        : 'Every $interval minutes',
                                  ),
                                if ((g['requestStatus'] as String? ?? '')
                                    .isNotEmpty)
                                  Text(requestLabel(g)),
                                if (g['requestStatus'] == 'COMPLETED' &&
                                    g['requestEffectState'] != 'VERIFIED' &&
                                    (g['requestDetail']?.toString() ?? '')
                                        .isNotEmpty)
                                  Text(g['requestDetail'].toString()),
                                if (g['requestCanRetry'] == true)
                                  TextButton.icon(
                                    onPressed:
                                        submitting ||
                                            publishingPaused ||
                                            automationOff ||
                                            g['promote'] != true ||
                                            g['promotionsReady'] != true
                                        ? null
                                        : () => retryUnsent(g),
                                    icon: const Icon(Icons.refresh),
                                    label: const Text('Retry unsent request'),
                                  ),
                                ExpansionTile(
                                  key: PageStorageKey('manage-$id'),
                                  tilePadding: EdgeInsets.zero,
                                  title: Text(
                                    'Manage group',
                                    style: TextStyle(
                                      color: Theme.of(
                                        context,
                                      ).colorScheme.primary,
                                      fontWeight: FontWeight.w500,
                                    ),
                                  ),
                                  expandedCrossAxisAlignment:
                                      CrossAxisAlignment.stretch,
                                  children: [
                                    Text(
                                      'Identity …${id.length > 8 ? id.substring(id.length - 8) : id} · ${g['originVerified'] == true ? 'Observed from WhatsApp' : 'Contact directory'}',
                                    ),
                                    TextButton(
                                      onPressed: () => editProfile(
                                        g,
                                        'name',
                                        'Correct saved group name',
                                        'Copy the complete name from WhatsApp. The next check verifies access.',
                                      ),
                                      child: const Text('Correct saved name'),
                                    ),
                                    if ((g['duplicateGroupId'] as String? ?? '')
                                        .isNotEmpty)
                                      TextButton(
                                        onPressed: submitting
                                            ? null
                                            : () => reviewDuplicate(g),
                                        child: const Text(
                                          'Compare same-name entries',
                                        ),
                                      ),
                                    TextButton.icon(
                                      onPressed: () => openGroup(id),
                                      icon: const Icon(Icons.open_in_new),
                                      label: const Text('Open group'),
                                    ),
                                    TextButton.icon(
                                      onPressed: previewInvite,
                                      icon: const Icon(Icons.link),
                                      label: const Text('Preview invite link'),
                                    ),
                                    TextButton.icon(
                                      onPressed: () => removeGroup(g),
                                      icon: const Icon(Icons.delete_outline),
                                      label: const Text('Remove from list'),
                                    ),
                                    if (g['listen'] == true &&
                                        (g['directoryMatchCount'] as num? ??
                                                1) ==
                                            1)
                                      Tooltip(
                                        message:
                                            'Choose media and publish in WhatsApp',
                                        child: TextButton.icon(
                                          onPressed: () => openGroupStatus(id),
                                          icon: const Icon(
                                            Icons.photo_outlined,
                                          ),
                                          label: const Text(
                                            'Open Group Status',
                                          ),
                                        ),
                                      ),
                                    if (g['listen'] == true &&
                                        g['promote'] == true &&
                                        g['promotionsReady'] == true &&
                                        g['paused'] == false &&
                                        (g['directoryMatchCount'] as num? ??
                                                1) ==
                                            1)
                                      TextButton.icon(
                                        onPressed: () => draftGroupStatus(
                                          id,
                                          g['name'] as String,
                                        ),
                                        icon: const Icon(Icons.edit_note),
                                        label: const Text('Draft Group Status'),
                                      ),
                                    if ((g['requestStatus'] as String? ?? '')
                                        .isNotEmpty)
                                      Text(requestLabel(g)),
                                    Text(
                                      'Last outcome: ${g['lastOutcome'] ?? 'No scheduled outcome yet'}',
                                    ),
                                    if ((g['lastPromotionAt'] as num? ?? 0) > 0)
                                      Text(
                                        'Last confirmed: ${DateTime.fromMillisecondsSinceEpoch((g['lastPromotionAt'] as num).toInt()).toLocal()}',
                                      ),
                                    if ((g['lastReason'] as String? ?? '')
                                        .isNotEmpty)
                                      Text('Details: ${g['lastReason']}'),
                                    TextButton.icon(
                                      onPressed: () => checkGroup(id),
                                      icon: const Icon(
                                        Icons.fact_check_outlined,
                                      ),
                                      label: const Text(
                                        'Check exact group · no send',
                                      ),
                                    ),
                                    if ((g['lastCheck']?.toString() ?? '')
                                        .isNotEmpty)
                                      Text('Latest check: ${g['lastCheck']}'),
                                    if (g['paused'] == true) ...[
                                      const Text(
                                        'Ads held · recovery checks use a 30-minute to 6-hour backoff.',
                                      ),
                                      TextButton(
                                        onPressed: g['promote'] == true
                                            ? () => update(g, 'resume', true)
                                            : null,
                                        child: const Text('Resume ads'),
                                      ),
                                      TextButton(
                                        onPressed:
                                            !publishingPaused &&
                                                !automationOff &&
                                                g['promote'] == true &&
                                                g['promotionsReady'] != false
                                            ? () => startFreshCampaign(g)
                                            : null,
                                        child: const Text('Start fresh ads'),
                                      ),
                                    ] else if ((g['nextPromotionAt'] as num? ??
                                            0) >
                                        0)
                                      Text(
                                        (g['nextPromotionAt'] as num).toInt() <=
                                                DateTime.now()
                                                    .millisecondsSinceEpoch
                                            ? 'Due · awaiting scheduler'
                                            : 'Next: ${DateTime.fromMillisecondsSinceEpoch((g['nextPromotionAt'] as num).toInt()).toLocal()}',
                                      ),
                                    ExpansionTile(
                                      tilePadding: EdgeInsets.zero,
                                      title: const Text('Topics & rules'),
                                      children: [
                                        for (final field in const {
                                          'purpose': 'Group purpose',
                                          'rules': 'Participation rules',
                                          'offerKeywords': 'Offer topics',
                                          'replyKeywords': 'Reply topics',
                                        }.entries)
                                          ListTile(
                                            contentPadding: EdgeInsets.zero,
                                            title: Text(field.value),
                                            subtitle: Text(
                                              (g[field.key] as String? ?? '')
                                                      .isEmpty
                                                  ? 'Not set'
                                                  : g[field.key] as String,
                                            ),
                                            trailing: const Icon(
                                              Icons.edit_outlined,
                                            ),
                                            onTap: () => editProfile(
                                              g,
                                              field.key,
                                              field.value,
                                              field.key.endsWith('Keywords')
                                                  ? 'Comma-separated topics. Blank allows all topics.'
                                                  : 'Owner guidance for this group only.',
                                            ),
                                          ),
                                      ],
                                    ),
                                    SwitchListTile.adaptive(
                                      contentPadding: EdgeInsets.zero,
                                      title: const Text('Listen'),
                                      subtitle: const Text('Read new messages'),
                                      value: g['listen'] == true,
                                      onChanged: (v) => update(g, 'listen', v),
                                    ),
                                    SwitchListTile.adaptive(
                                      contentPadding: EdgeInsets.zero,
                                      title: const Text('Reply'),
                                      subtitle: const Text(
                                        'Answer relevant questions',
                                      ),
                                      value: g['reply'] == true,
                                      onChanged: g['listen'] == true
                                          ? (v) => update(g, 'reply', v)
                                          : null,
                                    ),
                                    SwitchListTile.adaptive(
                                      contentPadding: EdgeInsets.zero,
                                      title: const Text('Post ads'),
                                      subtitle: Text(
                                        g['unsupportedDestination'] == true
                                            ? 'Self and Status entries cannot receive group promotions.'
                                            : 'Designed product and service posters',
                                      ),
                                      value: g['promote'] == true,
                                      onChanged:
                                          g['unsupportedDestination'] == true
                                          ? null
                                          : (v) => update(g, 'promote', v),
                                    ),
                                    DropdownButtonFormField<int>(
                                      initialValue: interval,
                                      decoration: const InputDecoration(
                                        labelText: 'Promotion interval',
                                      ),
                                      items: options
                                          .map(
                                            (v) => DropdownMenuItem(
                                              value: v,
                                              child: Text(
                                                v == 10080
                                                    ? 'Weekly'
                                                    : v == 1440
                                                    ? 'Daily'
                                                    : v < 60 || v % 60 != 0
                                                    ? 'Every $v minutes'
                                                    : 'Every ${v ~/ 60} hour(s)',
                                              ),
                                            ),
                                          )
                                          .toList(),
                                      onChanged: g['promote'] == true
                                          ? (v) {
                                              if (v != null) {
                                                update(g, 'intervalMinutes', v);
                                              }
                                            }
                                          : null,
                                    ),
                                    if (g['promote'] == true &&
                                        g['statusAssigned'] == true)
                                      groupStatusSchedule(g),
                                    if (g['promote'] == true &&
                                        g['promotionsReady'] != true)
                                      const Padding(
                                        padding: EdgeInsets.only(top: 8),
                                        child: Text(
                                          'Check group identity before posting ads.',
                                        ),
                                      ),
                                    if (g['promote'] == true)
                                      TextButton(
                                        onPressed: () => setCustomInterval(g),
                                        child: const Text(
                                          'Set custom interval',
                                        ),
                                      ),
                                  ],
                                ),
                              ],
                            ),
                          ),
                        ),
                      );
                    }),
                  ],
                ),
              ),
      ),
    );
  }
}

Widget _statusPill(BuildContext context, String label) {
  final ready = label == 'Interval posting enabled';
  final dark = Theme.of(context).brightness == Brightness.dark;
  final color = ready
      ? (dark ? const Color(0xff61dfaa) : const Color(0xff08704e))
      : label == 'Promotions off'
      ? Theme.of(context).colorScheme.onSurfaceVariant
      : dark
      ? const Color(0xffffc363)
      : const Color(0xff894400);
  return Row(
    children: [
      Icon(CupertinoIcons.circle_fill, size: 8, color: color),
      const SizedBox(width: 6),
      Expanded(
        child: Text(
          ready ? 'Ready' : label,
          style: TextStyle(
            color: color,
            fontSize: 13,
            fontWeight: FontWeight.w500,
          ),
        ),
      ),
    ],
  );
}
