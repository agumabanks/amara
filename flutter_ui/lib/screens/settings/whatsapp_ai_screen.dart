import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';

class WhatsAppAiScreen extends StatefulWidget {
  const WhatsAppAiScreen({super.key});
  @override
  State<WhatsAppAiScreen> createState() => _WhatsAppAiScreenState();
}

class _WhatsAppAiScreenState extends State<WhatsAppAiScreen> {
  final _model = TextEditingController(), _keys = TextEditingController();
  Map<String, dynamic>? _status;
  String _mode = 'shared';
  Set<String> _reserved = {};
  String? _error, _test;
  bool _busy = false, _dirty = false;
  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _model.dispose();
    _keys.clear();
    _keys.dispose();
    super.dispose();
  }

  String _message(Object e) => e is PlatformException
      ? e.message ?? 'WhatsApp AI is unavailable.'
      : 'Could not complete the request.';
  void _apply(Map<String, dynamic> status) {
    _status = status;
    _mode = status['mode'] as String;
    _model.text = status['model'] as String;
    _reserved = Set<String>.from(status['reserved'] as List);
    _keys.clear();
    _dirty = false;
  }

  Future<void> _load() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final status = await AgentChannel.whatsAppAiSettings();
      if (mounted) setState(() => _apply(status));
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() async {
    setState(() {
      _busy = true;
      _error = null;
      _test = null;
    });
    try {
      final status = await AgentChannel.saveWhatsAppAiSettings({
        'mode': _mode,
        'model': _model.text.trim(),
        'reserved': _reserved.toList(),
        if (_keys.text.trim().isNotEmpty) 'newKeys': _keys.text.trim(),
      });
      if (mounted) setState(() => _apply(status));
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _probe() async {
    setState(() {
      _busy = true;
      _error = null;
      _test = null;
    });
    try {
      final value = await AgentChannel.testWhatsAppAi();
      if (mounted)
        setState(
          () => _test = value['ready'] == true
              ? 'Reply AI answered in ${((value['elapsedMs'] as num) / 1000).toStringAsFixed(1)} seconds. No WhatsApp message was sent.'
              : 'The model answered, but the reply check needs review. No message was sent.',
        );
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _edit() => setState(() {
    _dirty = true;
    _test = null;
  });
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('WhatsApp reply AI')),
    body: _status == null
        ? Center(
            child: _busy
                ? const CircularProgressIndicator()
                : Padding(
                    padding: const EdgeInsets.all(24),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(_error ?? 'Settings unavailable.'),
                        TextButton(
                          onPressed: _load,
                          child: const Text('Retry'),
                        ),
                      ],
                    ),
                  ),
          )
        : ListView(
            padding: const EdgeInsets.all(20),
            children: [
              const Text(
                'Keep customer replies supplied',
                style: TextStyle(fontSize: 22, fontWeight: FontWeight.w600),
              ),
              const SizedBox(height: 8),
              const Text(
                'Reserved and dedicated credentials are used for customer replies, lead follow-ups and WhatsApp conversation decisions. Marketing cannot borrow them.',
              ),
              const SizedBox(height: 16),
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(14),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Reply credentials: ${_status!['replyKeyCount']} · Marketing credentials: ${_status!['generalKeyCount']}',
                      ),
                      Text(
                        _status!['allRejected'] == true
                            ? 'Reply credentials were rejected. Replace or review them.'
                            : (_status!['waitMs'] as num) > 0
                            ? 'Provider wait: ${((_status!['waitMs'] as num) / 1000).ceil()} seconds.'
                            : 'No known credential cooldown. Test to check the connection.',
                      ),
                      if ((_status!['capacity'] as Map?)?['limit_kind'] != null)
                        Text(
                          'Last provider limit: ${(_status!['capacity'] as Map)['limit_kind']} · HTTP ${(_status!['capacity'] as Map)['http_status']}',
                        ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 14),
              DropdownButtonFormField<String>(
                initialValue: _mode,
                key: ValueKey(_mode),
                decoration: const InputDecoration(
                  labelText: 'Credential routing',
                ),
                items: const [
                  DropdownMenuItem(value: 'shared', child: Text('Shared pool')),
                  DropdownMenuItem(
                    value: 'reserved',
                    child: Text('Reserve configured keys for WhatsApp'),
                  ),
                  DropdownMenuItem(
                    value: 'dedicated',
                    child: Text('Dedicated WhatsApp keys'),
                  ),
                ],
                onChanged: _busy
                    ? null
                    : (v) {
                        setState(() => _mode = v!);
                        _edit();
                      },
              ),
              if (_mode == 'reserved') ...[
                const SizedBox(height: 12),
                const Text(
                  'Selected keys stop serving marketing. Leave a key available for other AI work.',
                ),
                for (final raw in _status!['available'] as List)
                  Builder(
                    builder: (_) {
                      final row = Map<String, dynamic>.from(raw as Map);
                      return CheckboxListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(row['label'] as String),
                        value: _reserved.contains(row['id']),
                        onChanged: _busy
                            ? null
                            : (v) {
                                setState(() {
                                  if (v == true) {
                                    _reserved.add(row['id'] as String);
                                  } else {
                                    _reserved.remove(row['id']);
                                  }
                                });
                                _edit();
                              },
                      );
                    },
                  ),
              ],
              if (_mode == 'dedicated') ...[
                const SizedBox(height: 14),
                TextField(
                  controller: _keys,
                  obscureText: true,
                  autocorrect: false,
                  enableSuggestions: false,
                  enabled: !_busy,
                  onChanged: (_) => _edit(),
                  decoration: InputDecoration(
                    labelText: _status!['dedicatedKeyStored'] == true
                        ? 'Replace dedicated keys (leave blank to keep stored keys)'
                        : 'Dedicated Groq key',
                    helperText:
                        'Stored encrypted on this phone. Separate multiple keys with commas. Existing keys are never displayed.',
                  ),
                ),
              ],
              const SizedBox(height: 18),
              TextField(
                controller: _model,
                enabled: !_busy,
                autocorrect: false,
                onChanged: (_) => _edit(),
                decoration: const InputDecoration(
                  labelText: 'WhatsApp Groq model ID',
                  helperText:
                      'Use a model enabled for your Groq project and with enough reply capacity.',
                ),
              ),
              const SizedBox(height: 16),
              const Text(
                'Groq applies quotas at organization level. Multiple keys in one organization can still share limits. A separate routing lane needs available model capacity; a new key alone does not add quota.',
              ),
              const SizedBox(height: 12),
              const Text(
                'The owner’s 30-second response window, contact permissions and conversation checks still apply. Provider or network waits remain visible.',
              ),
              if (_busy)
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 16),
                  child: LinearProgressIndicator(),
                ),
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  child: Text(
                    _error!,
                    style: const TextStyle(color: Colors.amber),
                  ),
                ),
              if (_test != null)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  child: Text(_test!),
                ),
              const SizedBox(height: 14),
              FilledButton(
                onPressed: _busy || !_dirty ? null : _save,
                child: const Text('Save reply AI settings'),
              ),
              const SizedBox(height: 8),
              OutlinedButton.icon(
                onPressed: _busy || _dirty ? null : _probe,
                icon: const Icon(Icons.speed),
                label: const Text('Test reply AI · no message sent'),
              ),
              TextButton(
                onPressed: _busy || _dirty ? null : _load,
                child: const Text('Refresh health'),
              ),
            ],
          ),
  );
}
