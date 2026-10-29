import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'manager_updates_tile.dart';

/// A local scoped read independent of publication scans and Terminal IPC.
class ManagerUpdatesSection extends StatefulWidget {
  const ManagerUpdatesSection({
    super.key,
    required this.active,
    required this.scopeHint,
    required this.refreshGeneration,
  });
  final bool active;
  final String? scopeHint;
  final int refreshGeneration;

  @override
  State<ManagerUpdatesSection> createState() => _ManagerUpdatesSectionState();
}

class _ManagerUpdatesSectionState extends State<ManagerUpdatesSection> {
  static const channel = MethodChannel('com.sanaa.agent/core');
  List<String>? _updates;
  bool _loading = false, _unavailable = false;
  int _request = 0;

  @override
  void initState() {
    super.initState();
    _read();
  }

  @override
  void didUpdateWidget(covariant ManagerUpdatesSection oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.active != widget.active ||
        oldWidget.scopeHint != widget.scopeHint ||
        oldWidget.refreshGeneration != widget.refreshGeneration) {
      _read();
    }
  }

  Future<void> _read() async {
    final request = ++_request;
    final scope = widget.scopeHint;
    setState(() {
      _updates = null;
      _loading = widget.active && scope != null && scope.isNotEmpty;
      _unavailable = !_loading;
    });
    if (!_loading) return;
    try {
      final response = await channel
          .invokeMapMethod<String, dynamic>('scopedManagerUpdates')
          .timeout(const Duration(seconds: 10));
      if (!mounted || request != _request) return;
      final rows = response?['updates'];
      if (response?['scope'] != scope ||
          rows is! List ||
          rows.any((row) => row is! String)) {
        throw StateError('Scoped update read unconfirmed');
      }
      setState(() {
        _updates = rows.cast<String>();
        _unavailable = false;
      });
    } catch (_) {
      if (mounted && request == _request) {
        setState(() => _unavailable = true);
      }
    } finally {
      if (mounted && request == _request) {
        setState(() => _loading = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      ManagerUpdatesTile(
        updates: _updates,
        unavailable: _unavailable,
        loading: _loading,
      ),
      TextButton.icon(
        onPressed: widget.active ? _read : null,
        icon: const Icon(Icons.refresh),
        label: const Text('Check saved updates again'),
      ),
    ],
  );
}
