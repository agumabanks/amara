import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';

class BusinessIntakePreview extends StatefulWidget {
  const BusinessIntakePreview({super.key, required this.businessId, required this.revision});
  final String businessId;
  final int revision;
  @override State<BusinessIntakePreview> createState() => _BusinessIntakePreviewState();
}
class _BusinessIntakePreviewState extends State<BusinessIntakePreview> {
  bool _busy = false;
  String? _error;
  Future<void> _preview() async {
    if (_busy) return;
    setState(() { _busy = true; _error = null; });
    try {
      final result = await AgentChannel.businessIntakePreview(widget.businessId, widget.revision);
      if (result['business_id'] != widget.businessId || result['profile_revision'] != widget.revision ||
          result['mode'] != 'LOCAL_PREVIEW_ONLY' || result['external_actions_authorized'] != false ||
          result['qualification_verified'] != false || result['questions'] is! List) throw StateError('Preview context changed');
      final questions = (result['questions'] as List).cast<Map>();
      if (questions.length > 2 || questions.any((q) => q['question'] is! String)) throw StateError('Invalid preview');
      if (!mounted) return;
      await showDialog<void>(context: context, builder: (c) => AlertDialog(
        title: const Text('Local intake preview'),
        content: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('English preview only. No message sent. This is not a qualified lead.'),
          if (questions.isEmpty) const Text('No intake questions configured.'),
          for (final q in questions) Padding(padding: const EdgeInsets.only(top: 12), child: Text(q['question'] as String)),
          const SizedBox(height: 12),
          const Text('At most two missing details are shown at a time. A person must review answers.'),
        ])),
        actions: [TextButton(onPressed: () => Navigator.pop(c), child: const Text('Close'))],
      ));
    } catch (_) {
      if (mounted) setState(() => _error = 'Intake preview unavailable. Reopen the saved business. No message sent.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }
  @override Widget build(BuildContext context) => Column(children: [
    TextButton(onPressed: _busy ? null : _preview, child: Text(_busy ? 'Opening preview…' : 'Preview intake questions')),
    if (_error != null) Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
  ]);
}
