import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'ad_studio_screen.dart';

class WhatsAppGroupDiscoveryPanel extends StatefulWidget {
  const WhatsAppGroupDiscoveryPanel({
    super.key,
    required this.onChanged,
    required this.onManage,
    required this.onInvite,
  });
  final Future<void> Function() onChanged;
  final ValueChanged<String> onManage;
  final VoidCallback onInvite;
  @override
  State<WhatsAppGroupDiscoveryPanel> createState() =>
      _WhatsAppGroupDiscoveryPanelState();
}

class _WhatsAppGroupDiscoveryPanelState
    extends State<WhatsAppGroupDiscoveryPanel> {
  static const channel = MethodChannel('com.sanaa.agent/core');
  Map<String, dynamic> snapshot = {};
  bool busy = false;
  String query = '';
  String? error;
  @override
  void initState() {
    super.initState();
    read(scan: false);
  }

  Future<void> read({required bool scan}) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final value = await channel.invokeMapMethod<String, dynamic>(
        scan ? 'discoverWhatsAppGroups' : 'whatsappGroupDiscovery',
      );
      if (mounted) setState(() => snapshot = value ?? {});
    } on PlatformException catch (failure) {
      if (mounted)
        setState(
          () => error =
              failure.message ?? 'Could not discover groups. Try again.',
        );
    } catch (_) {
      if (mounted)
        setState(() => error = 'Could not load discovery. Try again.');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> add(String name, {required bool observed}) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      await channel.invokeMethod(
        observed ? 'addDiscoveredWhatsAppGroup' : 'addWhatsAppGroupByName',
        {'name': name},
      );
      await widget.onChanged();
      final value = await channel.invokeMapMethod<String, dynamic>(
        'whatsappGroupDiscovery',
      );
      if (!mounted) return;
      setState(() => snapshot = value ?? {});
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: const Text(
            'Group saved. Review its permissions and schedule in Groups.',
          ),
          action: SnackBarAction(
            label: 'Manage',
            onPressed: () => widget.onManage(name),
          ),
        ),
      );
    } on PlatformException catch (failure) {
      if (mounted)
        setState(() => error = failure.message ?? 'Group could not be added.');
    } catch (_) {
      if (mounted)
        setState(
          () => error = 'Group could not be added. Refresh and try again.',
        );
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> manual() async {
    var name = '';
    final value = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Add a WhatsApp group'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Text(
              'Copy its full name from WhatsApp. New groups start with monitoring, replies and ads off until you enable them.',
            ),
            const SizedBox(height: 12),
            TextField(
              autofocus: true,
              maxLength: 200,
              decoration: const InputDecoration(labelText: 'Full group name'),
              onChanged: (value) => name = value.trim(),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () {
              if (name.isNotEmpty) Navigator.pop(context, name);
            },
            child: const Text('Add group'),
          ),
        ],
      ),
    );
    if (value != null && mounted) await add(value, observed: false);
  }

  @override
  Widget build(BuildContext context) {
    final rows = (snapshot['groups'] as List? ?? [])
        .map((r) => Map<String, dynamic>.from(r as Map))
        .toList();
    final visible = rows.where(
      (r) => (r['name'] as String).toLowerCase().contains(
        query.toLowerCase().trim(),
      ),
    );
    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Text(
          'Discover your WhatsApp groups',
          style: Theme.of(context).textTheme.headlineSmall,
        ),
        const SizedBox(height: 8),
        const Text(
          'Find groups you already belong to. Choose which ones Amara manages.',
        ),
        const SizedBox(height: 16),
        FilledButton.icon(
          onPressed: busy ? null : () => read(scan: true),
          icon: const Icon(Icons.travel_explore),
          label: Text(busy ? 'Reading groups…' : 'Discover groups'),
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            OutlinedButton.icon(
              onPressed: busy ? null : manual,
              icon: const Icon(Icons.add),
              label: const Text('Add by name'),
            ),
            OutlinedButton.icon(
              onPressed: busy ? null : widget.onInvite,
              icon: const Icon(Icons.link),
              label: const Text('Open invite link'),
            ),
          ],
        ),
        if (busy)
          const Padding(
            padding: EdgeInsets.all(16),
            child: LinearProgressIndicator(),
          ),
        if (error != null)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 12),
            child: Text(
              error!,
              style: TextStyle(color: Theme.of(context).colorScheme.error),
            ),
          ),
        if ((snapshot['at'] as num? ?? 0) > 0) ...[
          const SizedBox(height: 16),
          Text(
            '${rows.length} found · ${rows.where((r) => r['state'] == 'new').length} new',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          Text(
            snapshot['complete'] == true
                ? 'Reached the end of the visible chat list.'
                : 'This is a partial scan. Discover again or add a missing group by its full name.',
          ),
          if (snapshot['fresh'] != true)
            const Text(
              'These results have expired. Discover again before adding a result.',
            ),
          const SizedBox(height: 12),
          TextField(
            decoration: const InputDecoration(
              labelText: 'Search discovered groups',
              prefixIcon: Icon(Icons.search),
            ),
            onChanged: (value) => setState(() => query = value),
          ),
          if (visible.isEmpty)
            const ListTile(title: Text('No matching groups found')),
          for (final row in visible)
            Card(
              child: ListTile(
                title: Text(row['name'] as String),
                subtitle: Text(switch (row['state']) {
                  'managed' =>
                    row['observedGroup'] == false
                        ? 'Saved name visible · group identity is checked before posting'
                        : 'Already in Groups',
                  'removed' =>
                    'Previously removed · restore with permissions off',
                  'review' =>
                    row['observedGroup'] == false
                        ? 'Name only · check the group in WhatsApp before adding by name'
                        : 'Same name or changed identity · review before use',
                  'revoked' => 'Access revoked · review permissions',
                  _ => 'New group · permissions start off',
                }),
                trailing: row['state'] == 'managed'
                    ? TextButton(
                        onPressed: busy
                            ? null
                            : () => widget.onManage(row['name'] as String),
                        child: const Text('Manage'),
                      )
                    : ['new', 'removed'].contains(row['state'])
                    ? TextButton(
                        onPressed: busy || snapshot['fresh'] != true
                            ? null
                            : () => add(row['name'] as String, observed: true),
                        child: Text(
                          row['state'] == 'removed' ? 'Restore' : 'Add',
                        ),
                      )
                    : const Icon(Icons.info_outline),
              ),
            ),
        ],
        const SizedBox(height: 16),
        const Text(
          'Discovery reads group names from WhatsApp. Archived or hidden chats may need manual addition. Open invite links in WhatsApp, choose whether to join there, then discover again.',
        ),
      ],
    );
  }
}

class WhatsAppGroupOptionsPanel extends StatefulWidget {
  const WhatsAppGroupOptionsPanel({super.key, required this.onChanged});
  final Future<void> Function() onChanged;
  @override
  State<WhatsAppGroupOptionsPanel> createState() =>
      _WhatsAppGroupOptionsPanelState();
}

class _WhatsAppGroupOptionsPanelState extends State<WhatsAppGroupOptionsPanel> {
  static const channel = MethodChannel('com.sanaa.agent/core');
  Map<String, dynamic>? settings;
  String? error;
  bool busy = false;
  @override
  void initState() {
    super.initState();
    read();
  }

  Future<void> read() async {
    try {
      final value = await channel.invokeMapMethod<String, dynamic>(
        'whatsappGroupsOverview',
      );
      if (mounted)
        setState(() {
          settings = value;
          error = null;
        });
    } catch (_) {
      if (mounted)
        setState(() => error = 'Group settings could not be loaded.');
    }
  }

  Future<void> setEnabled(bool value) async {
    setState(() => busy = true);
    try {
      if (await channel.invokeMethod<bool>('setAmaraSetting', {
            'key': 'whatsAppGroupsEnabled',
            'value': value,
          }) !=
          true)
        throw StateError('Not saved');
      await read();
      await widget.onChanged();
    } catch (_) {
      if (mounted)
        setState(
          () => error =
              'Group automation could not be changed. Refresh and try again.',
        );
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> editAdContact() async {
    var number = settings?['publicAdWhatsApp'] as String? ?? '';
    final value = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Public ad WhatsApp'),
        content: TextFormField(
          initialValue: number,
          keyboardType: TextInputType.phone,
          decoration: const InputDecoration(
            labelText: 'WhatsApp number',
            helperText:
                'Used for new ads across this phone. Blank uses the item contact or shop page.',
          ),
          onChanged: (value) => number = value.trim(),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, number),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value == null || !mounted) return;
    setState(() => busy = true);
    try {
      if (await channel.invokeMethod<bool>('setAmaraSetting', {
            'key': 'publicAdWhatsApp',
            'value': value,
          }) !=
          true)
        throw StateError('Not saved');
      await read();
      await widget.onChanged();
      if (mounted)
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('Public ad WhatsApp saved for new ads.'),
          ),
        );
    } catch (_) {
      if (mounted)
        setState(
          () => error =
              'Enter a valid WhatsApp number, including its country code.',
        );
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => ListView(
    padding: const EdgeInsets.all(16),
    children: [
      Text('Group settings', style: Theme.of(context).textTheme.headlineSmall),
      if (error != null)
        ListTile(
          title: Text(error!),
          trailing: IconButton(
            onPressed: read,
            icon: const Icon(Icons.refresh),
          ),
        ),
      if (settings == null && error == null) const LinearProgressIndicator(),
      if (settings != null) ...[
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.phone_outlined),
          title: const Text('Public ad WhatsApp'),
          subtitle: Text(
            (settings!['publicAdWhatsApp'] as String? ?? '').isEmpty
                ? 'Use the item contact or shop page'
                : settings!['publicAdWhatsApp'] as String,
          ),
          trailing: const Icon(Icons.edit_outlined),
          onTap: busy ? null : editAdContact,
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Group automation'),
          subtitle: const Text(
            'Allow replies and ads only in groups with the permissions you choose.',
          ),
          value: settings!['groupsEnabled'] == true,
          onChanged: busy ? null : setEnabled,
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.chat_bubble_outline),
          title: const Text('WhatsApp Autopilot'),
          subtitle: Text(
            settings!['whatsAppEnabled'] == true
                ? 'On · group permissions still apply individually'
                : 'Off · replies are paused. Permitted group ads can still run.',
          ),
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.power_settings_new),
          title: Text(
            settings!['ownerOn'] == true ? 'Amara is on' : 'Amara is off',
          ),
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.palette_outlined),
          title: const Text('Ad layout and publishing'),
          subtitle: Text(
            settings!['publishingPaused'] == true
                ? 'Ad publishing is paused'
                : 'Review templates, public contact and creative options',
          ),
          trailing: const Icon(Icons.chevron_right),
          onTap: () async {
            await Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const AdStudioScreen()),
            );
            if (mounted) {
              await read();
              await widget.onChanged();
            }
          },
        ),
      ],
      const Divider(),
      const ListTile(
        contentPadding: EdgeInsets.zero,
        leading: Icon(Icons.schedule),
        title: Text('Schedules and rules'),
        subtitle: Text(
          'Open Manage group to set its posting interval, purpose, rules and product keywords.',
        ),
      ),
      const ListTile(
        contentPadding: EdgeInsets.zero,
        leading: Icon(Icons.verified_user_outlined),
        title: Text('New groups start with permissions off'),
        subtitle: Text(
          'Monitoring, replies and ads are separate choices. Removing a group here keeps your WhatsApp membership.',
        ),
      ),
      const ListTile(
        contentPadding: EdgeInsets.zero,
        leading: Icon(Icons.fact_check_outlined),
        title: Text('Delivery is checked per group'),
        subtitle: Text(
          'A queued request is still waiting. Uncertain delivery stays held until its result is reviewed.',
        ),
      ),
    ],
  );
}
