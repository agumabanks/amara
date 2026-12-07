import '../../widgets/inset_settings.dart';
import '../../widgets/friendly_error.dart';
import 'dart:convert';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

class DailyPostingScreen extends StatefulWidget {
  final String platform;
  const DailyPostingScreen({super.key, required this.platform});
  @override
  State<DailyPostingScreen> createState() => _DailyPostingScreenState();
}

class _DailyPostingScreenState extends State<DailyPostingScreen> {
  static const _channel = MethodChannel('com.sanaa.agent/core');
  final _form = GlobalKey<FormState>();
  final _account = TextEditingController();
  final _fields = <String, TextEditingController>{};
  final _weights = List.generate(24, (_) => TextEditingController());
  Map<String, dynamic> _config = {};
  List<dynamic> _days = [];
  String _mode = 'fixed', _shop = '', _error = '';
  bool _loading = true, _saving = false;
  static const _labels = {
    'daily_min': 'Daily minimum',
    'daily_max': 'Daily maximum',
    'daily_ceiling': 'Daily limit',
    'quiet_start': 'Quiet from',
    'quiet_end': 'Quiet until',
    'min_gap_minutes': 'Minimum gap · minutes',
    'hourly_cap': 'Maximum per hour',
    'failure_keep_fraction': 'Retry target after trouble · 0–1',
    'pause_after_failures': 'Pause after consecutive failures',
    'timezone': 'Timezone',
  };

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final raw = await _channel.invokeMapMethod<String, dynamic>(
        'getDailyPostingSchedule',
        {'platform': widget.platform},
      );
      if (raw == null) throw StateError('Schedule unavailable');
      _config = Map<String, dynamic>.from(
        jsonDecode(raw['config'] as String) as Map,
      );
      _days = jsonDecode(raw['days'] as String) as List;
      _shop = raw['shop'] as String;
      _mode = raw['mode'] as String;
      _account.text = raw['account'] as String;
      for (final key in _labels.keys) {
        _fields[key] = TextEditingController(text: '${_config[key]}');
      }
      final weights = _config['hour_weights'] as List;
      for (var i = 0; i < 24; i++) {
        _weights[i].text = '${weights[i]}';
      }
    } catch (e) {
      _error = friendlyError(
        e,
        fallback: 'Couldn’t load the schedule. Try again.',
      );
    }
    if (mounted) setState(() => _loading = false);
  }

  @override
  void dispose() {
    _account.dispose();
    for (final c in _fields.values) {
      c.dispose();
    }
    for (final c in _weights) {
      c.dispose();
    }
    super.dispose();
  }

  String? _validate(String key, String? text) {
    final value = text?.trim() ?? '';
    if (key == 'timezone') return value.isEmpty ? 'Enter a timezone' : null;
    if (key.startsWith('quiet_')) {
      return RegExp(r'^(?:[01]\d|2[0-3]):[0-5]\d$').hasMatch(value)
          ? null
          : 'Use HH:mm';
    }
    if (key == 'failure_keep_fraction') {
      final n = double.tryParse(value);
      return n != null && n.isFinite && n >= 0 && n <= 1 ? null : 'Use 0–1';
    }
    final n = int.tryParse(value);
    if (n == null || n < (key == 'daily_min' ? 0 : 1)) {
      return 'Enter a valid count';
    }
    final limit = key == 'hourly_cap'
        ? 60
        : key == 'pause_after_failures'
        ? 10
        : 1440;
    if (n > limit) return 'Maximum $limit';
    return null;
  }

  Future<void> _save() async {
    if (_saving) return;
    if (!(_form.currentState?.validate() ?? false)) return;
    for (final key in _labels.keys) {
      final invalid = _validate(key, _fields[key]!.text);
      if (invalid != null) {
        setState(() => _error = '${_labels[key]}: $invalid');
        return;
      }
    }
    final config = Map<String, dynamic>.from(_config);
    for (final key in _labels.keys) {
      final text = _fields[key]!.text.trim();
      config[key] = key == 'timezone' || key.startsWith('quiet_')
          ? text
          : key == 'failure_keep_fraction'
          ? double.parse(text)
          : int.parse(text);
    }
    if ((config['daily_min'] as int) > (config['daily_max'] as int) ||
        (config['daily_max'] as int) > (config['daily_ceiling'] as int)) {
      setState(() => _error = 'Minimum ≤ maximum ≤ ceiling.');
      return;
    }
    final weights = _weights
        .map((c) => double.tryParse(c.text.trim()))
        .toList();
    if (weights.any((n) => n == null || !n.isFinite || n < 0) ||
        !weights.any((n) => n != null && n > 0)) {
      setState(
        () => _error =
            'Use 24 non-negative weights, with at least one above zero.',
      );
      return;
    }
    config['hour_weights'] = weights;
    setState(() {
      _saving = true;
      _error = '';
    });
    try {
      final accepted = await _channel
          .invokeMethod<bool>('saveDailyPostingSchedule', {
            'platform': widget.platform,
            'account': _account.text.trim(),
            'shop': _shop,
            'mode': _mode,
            'config': jsonEncode(config),
          });
      if (accepted != true) throw StateError('Schedule was not saved');
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Saved. Existing daily plans stay unchanged.'),
        ),
      );
    } catch (e) {
      if (mounted)
        setState(
          () => _error = friendlyError(
            e,
            fallback: 'Couldn’t save the schedule. Try again.',
          ),
        );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Widget _field(String key) => Padding(
    padding: const EdgeInsets.only(bottom: 12),
    child: TextFormField(
      key: ValueKey(key),
      controller: _fields[key],
      decoration: InputDecoration(labelText: _labels[key]),
      keyboardType: key == 'timezone' || key.startsWith('quiet_')
          ? TextInputType.text
          : const TextInputType.numberWithOptions(decimal: true),
      validator: (v) => _validate(key, v),
      onChanged: (_) => setState(() {}),
    ),
  );

  String _preview() {
    int? time(String key) {
      final text = _fields[key]?.text ?? '';
      if (!RegExp(r'^(?:[01]\d|2[0-3]):[0-5]\d$').hasMatch(text)) return null;
      final parts = text.split(':').map(int.parse).toList();
      return parts[0] * 60 + parts[1];
    }

    final start = time('quiet_start'), end = time('quiet_end');
    final low = int.tryParse(_fields['daily_min']?.text ?? '');
    final high = int.tryParse(_fields['daily_max']?.text ?? '');
    final gap = int.tryParse(_fields['min_gap_minutes']?.text ?? '');
    final cap = int.tryParse(_fields['hourly_cap']?.text ?? '');
    if (start == null ||
        end == null ||
        low == null ||
        high == null ||
        gap == null ||
        gap < 1 ||
        cap == null ||
        cap < 1)
      return 'Choose a daily count and safety limits.';
    final minutes = <int>[];
    final hourly = List.filled(24, 0);
    for (var m = 0; m < 1440; m++) {
      final quiet = start == end
          ? false
          : start < end
          ? m >= start && m < end
          : m >= start || m < end;
      final weight = double.tryParse(_weights[m ~/ 60].text) ?? 0;
      if (!quiet && weight.isFinite && weight > 0) {
        minutes.add(m);
        hourly[m ~/ 60]++;
      }
    }
    var last = -1440, gapBound = 0;
    for (final m in minutes) {
      if (m - last >= gap) {
        last = m;
        gapBound++;
      }
    }
    final maximum = math.min(
      gapBound,
      hourly.fold<int>(0, (sum, n) => sum + math.min(n, cap)),
    );
    final midpoint = (low + high) / 2;
    final average = midpoint > 0
        ? '${(minutes.length / midpoint).round()} min average spacing'
        : 'No posts requested';
    return '${low == high ? '$low' : '$low–$high'} posts/day · $average.\n'
        'Up to $maximum fit these limits; the planner lowers the count if needed. '
        'Times vary, with at least $gap min between posts and no more than $cap/hour.';
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: Text(
        '${widget.platform == 'tiktok' ? 'TikTok' : 'YouTube'} schedule',
      ),
    ),
    body: _loading
        ? const Center(child: CircularProgressIndicator())
        : _fields.isEmpty
        ? Center(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(_error, textAlign: TextAlign.center),
                TextButton(
                  onPressed: () {
                    setState(() {
                      _loading = true;
                      _error = '';
                    });
                    _load();
                  },
                  child: const Text('Try again'),
                ),
              ],
            ),
          )
        : Form(
            key: _form,
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  DropdownButtonFormField<String>(
                    initialValue: _mode,
                    decoration: const InputDecoration(
                      labelText: 'Posting mode',
                    ),
                    items: const [
                      DropdownMenuItem(
                        value: 'fixed',
                        child: Text('Fixed interval'),
                      ),
                      DropdownMenuItem(
                        value: 'daily',
                        child: Text('Daily plan'),
                      ),
                    ],
                    onChanged: _saving
                        ? null
                        : (v) => setState(() => _mode = v!),
                  ),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _account,
                    readOnly: widget.platform == 'youtube',
                    decoration: const InputDecoration(
                      labelText: 'Account handle',
                      hintText: '@youraccount',
                    ),
                    validator: (v) =>
                        _mode == 'fixed' && (v?.trim().isEmpty ?? true)
                        ? null
                        : RegExp(
                            r'^@[A-Za-z0-9._-]{2,100}$',
                          ).hasMatch(v?.trim() ?? '')
                        ? null
                        : 'Choose the exact account handle',
                  ),
                  const SizedBox(height: 12),
                  const Text(
                    'Choose how often Amara posts. Changes apply to the next daily plan.',
                  ),
                  const SizedBox(height: 16),
                  InsetGroup(
                    title: 'Posts per day',
                    children: [
                      for (final key in [
                        'daily_min',
                        'daily_max',
                        'daily_ceiling',
                      ])
                        Padding(
                          padding: const EdgeInsets.fromLTRB(16, 14, 16, 0),
                          child: _field(key),
                        ),
                    ],
                  ),
                  const Text(
                    'Use the same minimum and maximum for an exact daily target.',
                  ),
                  const SizedBox(height: 12),
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Text(
                        _preview(),
                        key: const ValueKey('schedule_preview'),
                      ),
                    ),
                  ),
                  ExpansionTile(
                    title: const Text('Safety & quiet hours'),
                    subtitle: const Text(
                      'Minimum gap, hourly cap and trouble back-off',
                    ),
                    children: [
                      for (final key in _labels.keys.where(
                        (k) => !k.startsWith('daily_'),
                      ))
                        _field(key),
                    ],
                  ),
                  ExpansionTile(
                    title: const Text('Hourly weights'),
                    subtitle: const Text(
                      'Choose the hours you prefer. Zero skips an hour.',
                    ),
                    children: [
                      Wrap(
                        spacing: 12,
                        runSpacing: 12,
                        children: List.generate(
                          24,
                          (i) => SizedBox(
                            width: 72,
                            child: TextFormField(
                              controller: _weights[i],
                              onChanged: (_) => setState(() {}),
                              keyboardType:
                                  const TextInputType.numberWithOptions(
                                    decimal: true,
                                  ),
                              decoration: InputDecoration(
                                labelText: '${i.toString().padLeft(2, '0')}:00',
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                  if (_error.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      child: Text(
                        _error,
                        style: TextStyle(
                          color: Theme.of(context).colorScheme.error,
                        ),
                      ),
                    ),
                  const SizedBox(height: 16),
                  FilledButton(
                    onPressed: _saving ? null : _save,
                    child: Text(_saving ? 'Saving…' : 'Save schedule'),
                  ),
                  if (_days.isNotEmpty) ...[
                    const SizedBox(height: 24),
                    const Text('Recent days'),
                    for (final row in _days)
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text('${row['day']}'),
                        subtitle: Text(
                          '${row['requested']} requested · ${row['planned']} planned · ${row['actual_verified']} verified',
                        ),
                        trailing: row['paused'] == true
                            ? const Text('Paused')
                            : null,
                      ),
                  ],
                ],
              ),
            ),
          ),
  );
}
