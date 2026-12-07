import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';

class UploadedOfferSheet extends StatefulWidget {
  const UploadedOfferSheet({super.key});
  @override
  State<UploadedOfferSheet> createState() => _UploadedOfferSheetState();
}

class _UploadedOfferSheetState extends State<UploadedOfferSheet> {
  final title = TextEditingController();
  final description = TextEditingController();
  final price = TextEditingController();
  Map<String, dynamic>? asset, identity;
  String? error;
  int hours = 6;
  bool busy = false;

  @override
  void dispose() {
    title.dispose();
    description.dispose();
    price.dispose();
    super.dispose();
  }

  Future<void> run(Future<void> Function() action) async {
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await action();
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.message ?? 'Try again.');
    } catch (_) {
      if (mounted)
        setState(() => error = 'Couldn’t save the offer. Try again.');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> pick() => run(() async {
    final shop = await AgentChannel.promoteUploadContext();
    final selected = await AgentChannel.pickAttachment(mediaOnly: true);
    if (mounted && selected != null) {
      setState(() {
        asset = selected;
        identity = shop;
      });
    }
  });

  Future<void> save() => run(() async {
    final result = await AgentChannel.savePromoteAsset({
      ...identity!,
      'uri': asset!['uri'],
      'title': title.text.trim(),
      'description': description.text.trim(),
      'price': price.text.trim(),
      'hours': hours,
    });
    if (mounted) Navigator.of(context).pop(result['active'] == true);
  });

  @override
  Widget build(BuildContext context) => SingleChildScrollView(
    padding: EdgeInsets.fromLTRB(
      20,
      0,
      20,
      MediaQuery.viewInsetsOf(context).bottom + 24,
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text('Your ad', style: Theme.of(context).textTheme.headlineSmall),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(CupertinoIcons.photo),
          title: Text(asset?['name']?.toString() ?? 'Choose a photo or video'),
          subtitle: const Text(
            'JPG, PNG, WebP or MP4 · 40 MiB · video up to 60s',
          ),
          onTap: busy ? null : pick,
        ),
        TextField(
          controller: title,
          enabled: !busy,
          maxLength: 140,
          onChanged: (_) => setState(() {}),
          decoration: const InputDecoration(labelText: 'Offer title'),
        ),
        TextField(
          controller: description,
          enabled: !busy,
          maxLength: 778,
          maxLines: 2,
          decoration: const InputDecoration(labelText: 'Details (optional)'),
        ),
        TextField(
          controller: price,
          enabled: !busy,
          maxLength: 80,
          decoration: const InputDecoration(
            labelText: 'Price and currency (optional)',
          ),
        ),
        DropdownButton<int>(
          value: hours,
          isExpanded: true,
          items: [1, 3, 6, 12, 24]
              .map(
                (n) => DropdownMenuItem(value: n, child: Text('$n-hour boost')),
              )
              .toList(),
          onChanged: busy ? null : (value) => setState(() => hours = value!),
        ),
        if (error != null)
          Text(
            error!,
            style: TextStyle(color: Theme.of(context).colorScheme.error),
          ),
        FilledButton(
          onPressed: busy || asset == null || title.text.trim().isEmpty
              ? null
              : save,
          child: busy
              ? const CupertinoActivityIndicator()
              : const Text('Start boost'),
        ),
      ],
    ),
  );
}
