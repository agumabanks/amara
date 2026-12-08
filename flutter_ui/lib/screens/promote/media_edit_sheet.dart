import 'dart:math' as math;
import 'dart:typed_data';
import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';

/// Local, reversible framing. The final compositor remains the approval authority.
class PromoteMediaEditor extends StatefulWidget {
  const PromoteMediaEditor({
    super.key,
    required this.item,
    required this.info,
    required this.aspect,
    required this.design,
    this.arrangement = 'single',
    this.assetCount = 1,
  });
  final Map<String, dynamic> item, info;
  final String aspect;
  final int design;
  final String arrangement;
  final int assetCount;
  @override
  State<PromoteMediaEditor> createState() => _PromoteMediaEditorState();
}

class _PromoteMediaEditorState extends State<PromoteMediaEditor> {
  late Map<String, dynamic> edit, info;
  int request = 0;
  bool loading = false;
  @override
  void initState() {
    super.initState();
    edit = {...widget.item};
    info = {...widget.info};
  }

  double value(String key, double fallback) =>
      (edit[key] as num?)?.toDouble() ?? fallback;
  Future<void> frame(double at) async {
    final ticket = ++request;
    setState(() => loading = true);
    try {
      final next = await AgentChannel.promoteMediaInfo(
        widget.item['uri'],
        aspect: widget.aspect,
        design: widget.design,
        atSeconds: at,
        arrangement: widget.arrangement,
        assetCount: widget.assetCount,
      );
      if (mounted && ticket == request) setState(() => info = next);
    } catch (_) {
      /* Keep the last readable frame; full playback is reviewed later. */
    } finally {
      if (mounted && ticket == request) setState(() => loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final duration = math.min(
      3600.0,
      (info['duration'] as num?)?.toDouble() ?? 0,
    );
    final turn = (edit['rotate'] as num?)?.toInt() ?? 0;
    final bytes = info['thumbnail'] as Uint8List?;
    final rawW = (info['width'] as num?)?.toDouble() ?? 1;
    final rawH = (info['height'] as num?)?.toDouble() ?? 1;
    final w = turn % 180 == 0 ? rawW : rawH, h = turn % 180 == 0 ? rawH : rawW;
    Widget slider(
      String key,
      String label,
      double min,
      double max,
      double fallback,
    ) => Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label),
        Slider(
          value: value(key, fallback).clamp(min, max),
          min: min,
          max: max,
          onChanged: (v) => setState(() => edit[key] = v),
        ),
      ],
    );
    return SafeArea(
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(
          20,
          8,
          20,
          24 + MediaQuery.viewInsetsOf(context).bottom,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('Edit scene', style: Theme.of(context).textTheme.titleLarge),
            Text(
              widget.item['name'] ?? 'Media',
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
            const SizedBox(height: 12),
            SizedBox(
              height: 240,
              child: Center(
                child: AspectRatio(
                  aspectRatio: (info['frameRatio'] as num?)?.toDouble() ?? 1,
                  child: ClipRect(
                    child: ColoredBox(
                      color: Color(
                        (info['matteColor'] as num?)?.toInt() ?? 0xff202526,
                      ),
                      child: LayoutBuilder(
                        builder: (context, c) {
                          final fit = edit['fit'] ?? 'contain';
                          final scale =
                              (fit == 'contain'
                                  ? math.min(c.maxWidth / w, c.maxHeight / h)
                                  : math.max(c.maxWidth / w, c.maxHeight / h)) *
                              value('zoom', 1);
                          final sw = w * scale, sh = h * scale;
                          return Stack(
                            children: [
                              if (bytes != null)
                                Positioned(
                                  left: (c.maxWidth - sw) * value('focalX', .5),
                                  top: (c.maxHeight - sh) * value('focalY', .5),
                                  width: sw,
                                  height: sh,
                                  child: RotatedBox(
                                    quarterTurns: turn ~/ 90,
                                    child: Image.memory(
                                      bytes,
                                      fit: BoxFit.fill,
                                    ),
                                  ),
                                ),
                              if (loading)
                                const Center(
                                  child: CircularProgressIndicator(),
                                ),
                            ],
                          );
                        },
                      ),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              children: [
                for (final option in const {
                  'contain': 'Fit whole image',
                  'cover': 'Fill frame',
                }.entries)
                  ChoiceChip(
                    label: Text(option.value),
                    selected: (edit['fit'] ?? 'contain') == option.key,
                    onSelected: (_) => setState(() => edit['fit'] = option.key),
                  ),
              ],
            ),
            slider('zoom', 'Zoom', 1, 2, 1),
            slider('focalX', 'Horizontal position', 0, 1, .5),
            slider('focalY', 'Vertical position', 0, 1, .5),
            TextButton.icon(
              onPressed: () =>
                  setState(() => edit['rotate'] = (turn + 90) % 360),
              icon: const Icon(Icons.rotate_right),
              label: Text('Rotate · $turn°'),
            ),
            if (duration > .5) ...[
              Text(
                'Trim clip · ${value('trimStart', 0).toStringAsFixed(1)}–${value('trimEnd', duration).toStringAsFixed(1)} seconds',
              ),
              RangeSlider(
                min: 0,
                max: duration,
                values: RangeValues(
                  value('trimStart', 0).clamp(0, duration),
                  value('trimEnd', duration).clamp(0, duration),
                ),
                onChanged: (v) {
                  if (v.end - v.start >= .5)
                    setState(() {
                      edit['trimStart'] = v.start;
                      edit['trimEnd'] = v.end;
                    });
                },
                onChangeEnd: (_) => frame(value('trimStart', 0)),
              ),
              const Text(
                'Review the finished video to check the trim and original audio.',
              ),
            ],
            Wrap(
              alignment: WrapAlignment.spaceBetween,
              spacing: 16,
              runSpacing: 8,
              children: [
                TextButton(
                  onPressed: () => setState(() {
                    edit = {
                      ...widget.item,
                      'fit': 'contain',
                      'zoom': 1.0,
                      'focalX': .5,
                      'focalY': .5,
                      'rotate': 0,
                    };
                  }),
                  child: const Text('Reset framing'),
                ),
                FilledButton(
                  onPressed: () => Navigator.pop(context, edit),
                  child: const Text('Apply edits'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
