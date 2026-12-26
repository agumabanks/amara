import 'dart:math';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';
import 'business_marketing_screen.dart';
import 'business_intake_preview.dart';
import 'learning_review_screen.dart';

class BusinessSetupScreen extends StatefulWidget {
  const BusinessSetupScreen({super.key});
  @override
  State<BusinessSetupScreen> createState() => _BusinessSetupScreenState();
}

class _BusinessSetupScreenState extends State<BusinessSetupScreen> {
  late Future<List<Map<String, dynamic>>> _profiles;
  late Future<List<Map<String, dynamic>>> _apps;
  bool _importing = false;
  String? _importError;
  Future<void> _importTerminal() async {
    if (_importing) return;
    setState(() {
      _importing = true;
      _importError = null;
    });
    try {
      final profile = await AgentChannel.importTerminalBusinessProfile();
      if (mounted) await _edit(profile);
    } catch (_) {
      if (mounted)
        setState(() {
          _importError =
              'Could not verify the signed-in Soko business. Open Soko Terminal, check its business, then try again. Existing drafts are kept.';
        });
    } finally {
      if (mounted)
        setState(() {
          _importing = false;
        });
    }
  }

  @override
  void initState() {
    super.initState();
    _reload();
  }

  void _reload() {
    _apps = AgentChannel.businessChannelInventory().timeout(
      const Duration(seconds: 10),
    );
    _apps
        .ignore(); // The app inventory may finish before the profile list builds.
    _profiles = AgentChannel.businessProfiles().timeout(
      const Duration(seconds: 10),
    );
  }

  Future<void> _edit(Map<String, dynamic> profile) async {
    await Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => BusinessProfileEditor(profile: profile),
      ),
    );
    if (mounted) setState(_reload);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Your businesses')),
    floatingActionButton: FloatingActionButton.extended(
      onPressed: () => _edit(const {}),
      icon: const Icon(Icons.add),
      label: const Text('Add business'),
    ),
    body: FutureBuilder<List<Map<String, dynamic>>>(
      future: _profiles,
      builder: (context, snapshot) {
        if (snapshot.hasError)
          return Center(
            child: Padding(
              padding: const EdgeInsets.all(24),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Text(
                    'We could not open your saved business information. Existing records have been kept.',
                  ),
                  TextButton(
                    onPressed: () => setState(_reload),
                    child: const Text('Try again'),
                  ),
                ],
              ),
            ),
          );
        if (!snapshot.hasData)
          return const Center(child: CircularProgressIndicator());
        final profiles = snapshot.data!;
        return ListView(
          padding: const EdgeInsets.fromLTRB(20, 16, 20, 100),
          children: [
            const Text(
              'Save the basics so you do not need to enter them again.',
            ),
            const SizedBox(height: 12),
            const Text(
              'Drafts only. Saving does not connect accounts or turn on posting or customer replies.',
            ),
            const SizedBox(height: 12),
            OutlinedButton(
              onPressed: _importing ? null : _importTerminal,
              child: Text(
                _importing
                    ? 'Checking Soko business…'
                    : 'Use business signed into Soko Terminal',
              ),
            ),
            if (_importError != null)
              Text(
                _importError!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            ListTile(contentPadding:EdgeInsets.zero,title:const Text('Review recent work'),
              subtitle:const Text('Signed-in Soko business only. No automatic changes.'),
              trailing:const Icon(Icons.chevron_right),onTap:()=>Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>const LearningReviewScreen()))),
            const SizedBox(height: 20),
            if (profiles.isEmpty)
              const Text('No business saved yet. Tap Add business to begin.'),
            FutureBuilder<List<Map<String, dynamic>>>(
              future: _apps,
              builder: (context, apps) {
                if (apps.hasError)
                  return const ListTile(
                    title: Text('Apps could not be checked'),
                    subtitle: Text(
                      'Account readiness is unknown. Try again to refresh.',
                    ),
                  );
                if (!apps.hasData)
                  return const ListTile(
                    title: Text('Checking known channel apps…'),
                  );
                return ExpansionTile(
                  title: const Text('Channel apps on this phone'),
                  subtitle: Text(
                    apps.data!.isEmpty
                        ? 'No inventory returned. Account readiness is unknown.'
                        : 'An installed app still needs account verification. Paid ads are unavailable.',
                  ),
                  children: [
                    if (apps.data!.isNotEmpty &&
                        apps.data!.first['observedAt'] is num)
                      ListTile(
                        title: const Text('Last checked on this phone'),
                        subtitle: Text(
                          DateTime.fromMillisecondsSinceEpoch(
                            (apps.data!.first['observedAt'] as num).toInt(),
                          ).toLocal().toString(),
                        ),
                      ),
                    for (final app in apps.data!)
                      ListTile(
                        title: Text(app['channel'].toString()),
                        subtitle: Text(switch (app['presence']) {
                          'INSTALLED' => 'App found · account not checked',
                          'DISABLED' => 'App is disabled',
                          'NOT_AVAILABLE' => 'App not available',
                          _ => 'Could not check this app',
                        }),
                      ),
                  ],
                );
              },
            ),
            for (final profile in profiles)
              Card(
                child: Column(children: [
                  ListTile(
                    title: Text(profile['public_name'] as String),
                    subtitle: Text('${profile['category']} · Saved draft'),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => _edit(profile),
                  ),
                  BusinessIntakePreview(businessId: profile['business_id'].toString(), revision: (profile['revision'] as num).toInt()),
                  TextButton.icon(icon: const Icon(Icons.edit_note),label:const Text('Create a marketing draft'),
                    onPressed: () => Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => BusinessMarketingScreen(
                      businessId:profile['business_id'].toString(),revision:(profile['revision'] as num).toInt(),
                      businessName:profile['public_name'].toString())))),
                ]),
              ),
          ],
        );
      },
    ),
  );
}

class BusinessProfileEditor extends StatefulWidget {
  const BusinessProfileEditor({super.key, required this.profile});
  final Map<String, dynamic> profile;
  @override
  State<BusinessProfileEditor> createState() => _BusinessProfileEditorState();
}

class _BusinessProfileEditorState extends State<BusinessProfileEditor> {
  final _form = GlobalKey<FormState>();
  late final String _businessId;
  String _newBusinessId() {
    final random = Random.secure();
    final bytes = List.generate(16, (_) => random.nextInt(256));
    bytes[6] = (bytes[6] & 15) | 64;
    bytes[8] = (bytes[8] & 63) | 128;
    final hex = bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
    return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}';
  }

  final _fields = <String, TextEditingController>{};
  bool _saving = false;
  final _intakeFields = <String>{};
  static const _intakeLabels = {'service': 'Product or service', 'dates': 'Dates', 'group_size': 'Number of people', 'budget': 'Budget (optional to answer)', 'location': 'Service area', 'contact_preference': 'Preferred contact method'};
  late int _revision;
  int _validDays = 30;
  bool _publicFactsConfirmed = false;
  String? _error;
  static const _labels = {
    'public_name': 'Business name',
    'category': 'Type of business (your own words)',
    'description': 'What does your business do?',
    'timezone': 'Time zone, for example Africa/Kampala',
    'currency': 'Currency, for example UGX or USD',
    'offerings': 'Products or services and public prices',
    'faq': 'Common questions and approved answers',
    'human_only_topics': 'Topics Amara must pass to a person',
    'brand_voice': 'How should your public posts sound?',
  };
  @override
  void initState() {
    super.initState();
    _businessId = widget.profile['business_id']?.toString() ?? _newBusinessId();
    _revision = (widget.profile['revision'] as num? ?? 0).toInt();
    final intake = widget.profile['intake'];
    if (intake is Map && intake['fields'] is List) _intakeFields.addAll((intake['fields'] as List).whereType<String>());
    for (final key in _labels.keys) {
      _fields[key] = TextEditingController(
        text:
            widget.profile[key]?.toString() ??
            (key == 'timezone'
                ? 'Africa/Kampala'
                : key == 'currency'
                ? 'UGX'
                : ''),
      );
    }
  }

  @override
  void dispose() {
    for (final field in _fields.values) {
      field.dispose();
    }
    super.dispose();
  }

  Future<void> _delete() async {
    if (_saving) return;
    final confirm = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Delete saved business draft?'),
        content: const Text(
          'Remove this draft from this phone? Other business records and activity receipts are kept. Android will ask you to confirm with your screen lock.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Delete draft'),
          ),
        ],
      ),
    );
    if (confirm != true || !mounted) return;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final response = await AgentChannel.deleteBusinessProfile(
        _businessId,
        _revision,
      );
      if (response['deleted'] != true)
        throw StateError('Deletion was not confirmed');
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              response['keyCleanupConfirmed'] == true
                  ? 'Saved business draft deleted'
                  : 'Draft removed. Encryption key cleanup could not be confirmed.',
            ),
          ),
        );
        Navigator.of(context).pop();
      }
    } catch (error) {
      if (mounted)
        setState(() {
          _error = error is PlatformException
              ? error.message ??
                    'Deletion was not confirmed. Reopen the business list before trying again.'
              : 'Deletion was not confirmed. Reopen the business list before trying again.';
        });
    } finally {
      if (mounted)
        setState(() {
          _saving = false;
        });
    }
  }

  Future<void> _save({bool review = false}) async {
    if (_saving ||
        (review && !_publicFactsConfirmed) ||
        !_form.currentState!.validate())
      return;
    var draftSaved = false;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final saved = await AgentChannel.saveBusinessProfile({
        ...widget.profile,
        'business_id': _businessId,
        'revision': _revision,
        'intake': {'version': 1, 'fields': _intakeLabels.keys.where(_intakeFields.contains).toList()},
        for (final field in _fields.entries) field.key: field.value.text.trim(),
      });
      if (saved['business_id'] != _businessId ||
          saved['revision'] != _revision + 1) {
        throw StateError('Save acknowledgement did not match');
      }
      _revision = (saved['revision'] as num).toInt();
      draftSaved = true;
      if (review) {
        final reviewed = await AgentChannel.reviewBusinessFacts(
          _businessId,
          _revision,
          _validDays,
        );
        if (reviewed['business_id'] != _businessId ||
            reviewed['revision'] != _revision + 1 ||
            reviewed['fact_review'] is! Map) {
          throw StateError('Review acknowledgement did not match');
        }
        _revision = (reviewed['revision'] as num).toInt();
      }
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              review
                  ? 'Public facts approved for drafting only'
                  : 'Business draft saved',
            ),
          ),
        );
        Navigator.of(context).pop();
      }
    } catch (_) {
      if (mounted)
        setState(() {
          _error = draftSaved
              ? 'Draft saved. Fact review was not confirmed. Your entries are kept. You can try again; Android will ask for your screen lock.'
              : 'Could not save. Your entries are still here. Check the time zone and currency. If another edit was saved, reopen the business before trying again.';
        });
    } finally {
      if (mounted)
        setState(() {
          _saving = false;
        });
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Business information')),
    body: Form(
      key: _form,
      child: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          const Text(
            'Enter public business information only. Do not add passwords, private customer files or banking information.',
          ),
          const SizedBox(height: 12),
          const Text(
            'This is a saved draft. It does not give Amara permission to post or send messages.',
          ),
          for (final field in _fields.entries)
            Padding(
              padding: const EdgeInsets.only(top: 18),
              child: TextFormField(
                controller: field.value,
                enabled: !_saving,
                decoration: InputDecoration(
                  labelText: _labels[field.key],
                  helperText: field.key=='brand_voice' ? 'For example: warm, simple English, no slang. Public style only; no customer details or private examples.' : null,
                  helperMaxLines: 4,
                  border: const OutlineInputBorder(),
                ),
                minLines: 1,
                maxLines:
                    [
                      'description',
                      'offerings',
                      'faq',
                      'human_only_topics',
                      'brand_voice',
                    ].contains(field.key)
                    ? 5
                    : 1,
                maxLength: ['public_name', 'category'].contains(field.key)
                    ? 160
                    : 6000,
                validator: (value) =>
                    [
                          'public_name',
                          'category',
                          'timezone',
                          'currency',
                        ].contains(field.key) &&
                        (value?.trim().isEmpty ?? true)
                    ? 'Please fill this in'
                    : null,
              ),
            ),
          const SizedBox(height: 20),
          const Text('Details your team needs from an inquiry', style: TextStyle(fontWeight: FontWeight.bold)),
          const Text('Choose only relevant details. This saves a draft setup; Amara will not ask customers or qualify leads yet. Refused answers need human review.'),
          for (final field in _intakeLabels.entries) CheckboxListTile(contentPadding: EdgeInsets.zero,
            title: Text(field.value), value: _intakeFields.contains(field.key), onChanged: _saving ? null : (v) => setState(() {
              if (v == true) _intakeFields.add(field.key); else _intakeFields.remove(field.key);
            })),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Text(
                _error!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            ),
          const SizedBox(height: 20),
          FilledButton(
            onPressed: _saving ? null : () => _save(),
            child: Text(_saving ? 'Saving…' : 'Save business draft'),
          ),
          const SizedBox(height: 20),
          const Text(
            'Approve public facts for drafting',
            style: TextStyle(fontWeight: FontWeight.bold),
          ),
          const Text(
            'Amara may use approved facts in drafts. This does not connect accounts, send data to a model, or allow posting or customer messages. Editing the saved information cancels the previous review.',
          ),
          DropdownButtonFormField<int>(
            initialValue: _validDays,
            decoration: const InputDecoration(
              labelText: 'Review expires after',
            ),
            items: [
              for (final days in [7, 30, 90])
                DropdownMenuItem(value: days, child: Text('$days days')),
            ],
            onChanged: _saving
                ? null
                : (value) => setState(() {
                    _validDays = value!;
                  }),
          ),
          CheckboxListTile(
            value: _publicFactsConfirmed,
            onChanged: _saving
                ? null
                : (value) => setState(() {
                    _publicFactsConfirmed = value == true;
                  }),
            title: const Text(
              'I checked these public business details and they are correct.',
            ),
            contentPadding: EdgeInsets.zero,
          ),
          OutlinedButton(
            onPressed: _saving || !_publicFactsConfirmed
                ? null
                : () => _save(review: true),
            child: const Text('Save and approve for drafting'),
          ),
          const Text(
            'Android will ask you to confirm with your screen lock. Private customer information and human-only topics are not public marketing facts.',
          ),
          if (_revision > 0)
            TextButton(
              onPressed: _saving ? null : _delete,
              child: const Text('Delete saved draft'),
            ),
        ],
      ),
    ),
  );
}
