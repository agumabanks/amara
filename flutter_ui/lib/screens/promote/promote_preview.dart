import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../bridge/agent_channel.dart';

/// Render just the selected ad. A long campaign can have up to 100 images.
class PromotePreview extends StatefulWidget {
  const PromotePreview({
    super.key,
    required this.id,
    required this.revision,
    required this.count,
    required this.groups,
  });

  final String id;
  final int revision;
  final int count;
  final Map<String, String> groups;

  @override
  State<PromotePreview> createState() => _PromotePreviewState();
}

class _PromotePreviewState extends State<PromotePreview> {
  int _index = 0;
  late Future<Map<String, dynamic>> _preview;

  @override
  void initState() {
    super.initState();
    _preview = _load();
  }

  Future<Map<String, dynamic>> _load() async {
    final result = await AgentChannel.previewPromoteDraft(
      id: widget.id,
      revision: widget.revision,
      index: _index,
    );
    if (result['index'] != _index ||
        result['image'] is! Uint8List ||
        result['caption'] is! String ||
        result['offsetMillis'] is! int) {
      throw const FormatException('Incomplete preview');
    }
    return result;
  }

  void _select(int index) => setState(() {
    _index = index;
    _preview = _load();
  });

  String _timing(int offset) {
    if (offset == 0) return 'On activation';
    final duration = Duration(milliseconds: offset);
    final days = duration.inDays;
    final hours = duration.inHours % 24;
    final minutes = duration.inMinutes % 60;
    return [
      if (days > 0) '${days}d',
      if (hours > 0) '${hours}h',
      if (minutes > 0) '${minutes}m',
      if (duration.inMinutes == 0) '${duration.inSeconds}s',
      'after activation',
    ].join(' ');
  }

  @override
  Widget build(BuildContext context) => FractionallySizedBox(
    heightFactor: .9,
    child: SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 20),
        child: FutureBuilder<Map<String, dynamic>>(
          future: _preview,
          builder: (context, snapshot) {
            final loading = snapshot.connectionState != ConnectionState.done;
            final result = snapshot.data;
            final error = snapshot.error;
            return Column(
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        'Ad preview',
                        style: Theme.of(context).textTheme.titleLarge,
                      ),
                    ),
                    IconButton(
                      tooltip: 'Close preview',
                      onPressed: () => Navigator.pop(context),
                      icon: const Icon(Icons.close),
                    ),
                  ],
                ),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    IconButton(
                      tooltip: 'Previous ad',
                      onPressed: loading || _index == 0
                          ? null
                          : () => _select(_index - 1),
                      icon: const Icon(Icons.chevron_left),
                    ),
                    DropdownButton<int>(
                      value: _index,
                      underline: const SizedBox.shrink(),
                      items: List.generate(
                        widget.count,
                        (i) => DropdownMenuItem(
                          value: i,
                          child: Text('Ad ${i + 1} of ${widget.count}'),
                        ),
                      ),
                      onChanged: loading
                          ? null
                          : (i) {
                              if (i != null && i != _index) _select(i);
                            },
                    ),
                    IconButton(
                      tooltip: 'Next ad',
                      onPressed: loading || _index + 1 == widget.count
                          ? null
                          : () => _select(_index + 1),
                      icon: const Icon(Icons.chevron_right),
                    ),
                  ],
                ),
                if (loading)
                  const Expanded(
                    child: Center(child: CircularProgressIndicator()),
                  )
                else if (result == null)
                  Expanded(
                    child: Center(
                      child: SingleChildScrollView(
                        child: Column(
                          children: [
                            Text(
                              error is PlatformException
                                  ? error.message ?? 'Preview unavailable'
                                  : 'Preview unavailable',
                              textAlign: TextAlign.center,
                            ),
                            TextButton(
                              onPressed: () => _select(_index),
                              child: const Text('Try again'),
                            ),
                          ],
                        ),
                      ),
                    ),
                  )
                else
                  Expanded(
                    child: ListView(
                      key: ValueKey(_index),
                      padding: const EdgeInsets.only(bottom: 24),
                      children: [
                        Text(
                          widget.groups[result['targetId']] ??
                              'Unavailable group',
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                        Text(_timing(result['offsetMillis'] as int)),
                        const SizedBox(height: 12),
                        Center(
                          child: ConstrainedBox(
                            constraints: const BoxConstraints(maxWidth: 480),
                            child: AspectRatio(
                              aspectRatio: 1,
                              child: Image.memory(
                                result['image'] as Uint8List,
                                semanticLabel: 'Ad artwork',
                                errorBuilder: (_, _, _) => const Center(
                                  child: Text('Could not display artwork.'),
                                ),
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(height: 16),
                        SelectableText(result['caption'] as String),
                        const Divider(height: 32),
                        const Text(
                          'Draft only. Amara checks the catalogue again before posting, so prices and availability may change.',
                        ),
                      ],
                    ),
                  ),
              ],
            );
          },
        ),
      ),
    ),
  );
}
