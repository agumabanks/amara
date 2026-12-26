import 'package:flutter/material.dart';

/// Metadata comes from the native catalogue. Adding a registered design needs no UI list edit.
class AdTemplateGallery extends StatefulWidget {
  const AdTemplateGallery({
    super.key,
    required this.channel,
    required this.templates,
    required this.enabled,
    required this.comparing,
    required this.channelEnabled,
    required this.busy,
    required this.image,
    required this.onChannel,
    required this.onUse,
    required this.onPreview,
    required this.onCompare,
    required this.onOpenComparison,
  });
  final String channel;
  final List<Map<String, dynamic>> templates;
  final List<String> enabled;
  final Set<String> comparing;
  final bool channelEnabled, busy;
  final Widget Function(String id) image;
  final ValueChanged<bool> onChannel;
  final void Function(String id, bool enabled) onUse;
  final ValueChanged<String> onPreview, onCompare;
  final VoidCallback onOpenComparison;
  @override
  State<AdTemplateGallery> createState() => _AdTemplateGalleryState();
}

class _AdTemplateGalleryState extends State<AdTemplateGallery> {
  String _collection = 'All', _query = '';
  bool _showSearch = false;

  @override
  void didUpdateWidget(covariant AdTemplateGallery oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.channel != widget.channel) {
      _collection = 'All';
      _query = '';
      _showSearch = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final w = widget;
    final scheme = Theme.of(context).colorScheme;
    final collections = {
      ...w.templates
          .where((d) => d['isNew'] == true)
          .map((d) => d['collection'] as String),
      ...w.templates.map((d) => d['collection'] as String),
    };
    final designs = w.templates.where((d) {
      final selected = w.enabled.contains(d['id']);
      final matches =
          _collection == 'All' ||
          (_collection == 'Selected'
              ? selected
              : _collection == d['collection']);
      return matches &&
          '${d['name']} ${d['description']}'.toLowerCase().contains(_query);
    }).toList();
    return LayoutBuilder(
      builder: (context, constraints) {
        final scale = MediaQuery.textScalerOf(context).scale(16) / 16;
        final columns = constraints.maxWidth >= 740
            ? (constraints.maxWidth / (330 * scale)).floor().clamp(1, 3)
            : w.channel == 'groups' &&
                  constraints.maxWidth >= 300 &&
                  scale < 1.35
            ? 2
            : 1;
        final rows = (designs.length / columns).ceil();
        return ListView.builder(
          key: const ValueKey('template-gallery'),
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          itemCount: rows + 2,
          itemBuilder: (context, index) {
            if (index == 0) {
              return Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          'Choose a look',
                          style: Theme.of(context).textTheme.titleLarge
                              ?.copyWith(fontWeight: FontWeight.w700),
                        ),
                      ),
                      IconButton(
                        key: const ValueKey('template-search'),
                        tooltip: _showSearch
                            ? 'Close template search'
                            : 'Find a template',
                        onPressed: () => setState(() {
                          _showSearch = !_showSearch;
                          if (!_showSearch) _query = '';
                        }),
                        icon: Icon(_showSearch ? Icons.close : Icons.search),
                      ),
                    ],
                  ),
                  if (constraints.maxWidth >= 350 || scale >= 1.35) ...[
                    Text(
                      'Choose a design. See your product. Save your choices.',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    const SizedBox(height: 8),
                  ],
                  Text(
                    '${w.enabled.length} selected · ${w.channel == 'groups' ? 'Square samples' : 'Portrait samples'}',
                    style: Theme.of(context).textTheme.bodySmall?.copyWith(
                      color: scheme.onSurfaceVariant,
                    ),
                  ),
                  if (!w.channelEnabled)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: const Icon(Icons.pause_circle_outline),
                      title: const Text('Designs off for this channel'),
                      trailing: TextButton(
                        onPressed: w.busy ? null : () => w.onChannel(true),
                        child: const Text('Enable'),
                      ),
                    ),
                  if (_showSearch) ...[
                    const SizedBox(height: 12),
                    TextField(
                      autofocus: true,
                      decoration: const InputDecoration(
                        labelText: 'Find a template',
                        prefixIcon: Icon(Icons.search),
                      ),
                      onChanged: (v) =>
                          setState(() => _query = v.trim().toLowerCase()),
                    ),
                  ],
                  const SizedBox(height: 12),
                  SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: [
                        for (final collection in [
                          'All',
                          'Selected',
                          ...collections,
                        ])
                          Padding(
                            padding: const EdgeInsets.only(right: 8),
                            child: ChoiceChip(
                              key: ValueKey('collection-$collection'),
                              label: Text(
                                collection,
                                style: const TextStyle(fontSize: 12),
                              ),
                              visualDensity: VisualDensity.compact,
                              selected: _collection == collection,
                              onSelected: (_) =>
                                  setState(() => _collection = collection),
                            ),
                          ),
                      ],
                    ),
                  ),
                  if (w.channelEnabled && w.enabled.isEmpty)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 8),
                      child: Text(
                        'Select at least one design for Amara to use.',
                        style: TextStyle(color: scheme.error),
                      ),
                    ),
                  if (w.comparing.isNotEmpty)
                    Wrap(
                      crossAxisAlignment: WrapCrossAlignment.center,
                      spacing: 8,
                      children: [
                        Text('${w.comparing.length} of 3 added to compare'),
                        TextButton.icon(
                          key: const ValueKey('compare-templates'),
                          onPressed: w.busy || w.comparing.length < 2
                              ? null
                              : w.onOpenComparison,
                          icon: const Icon(Icons.compare_outlined),
                          label: const Text('Compare designs'),
                        ),
                      ],
                    ),
                  if (designs.isEmpty)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 24),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text(
                            'No matching templates. Try another collection or search.',
                          ),
                          TextButton(
                            onPressed: () => setState(() {
                              _collection = 'All';
                              _query = '';
                              _showSearch = false;
                            }),
                            child: const Text('Show all designs'),
                          ),
                        ],
                      ),
                    ),
                  const SizedBox(height: 8),
                ],
              );
            }
            if (index == rows + 1) {
              return Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text(
                  'Amara rotates your selected designs for new ads. Preview each with your product before saving.',
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: scheme.onSurfaceVariant,
                  ),
                ),
              );
            }
            return Padding(
              padding: const EdgeInsets.only(bottom: 12),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  for (var column = 0; column < columns; column++) ...[
                    if (column > 0) const SizedBox(width: 12),
                    Expanded(
                      child: (index - 1) * columns + column < designs.length
                          ? _card(
                              context,
                              designs[(index - 1) * columns + column],
                            )
                          : const SizedBox.shrink(),
                    ),
                  ],
                ],
              ),
            );
          },
        );
      },
    );
  }

  Widget _card(BuildContext context, Map<String, dynamic> d) {
    final w = widget;
    final id = d['id'] as String;
    final selected = w.enabled.contains(id);
    final scheme = Theme.of(context).colorScheme;
    return Card(
      key: ValueKey('template-$id'),
      margin: EdgeInsets.zero,
      clipBehavior: Clip.antiAlias,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(18),
        side: BorderSide(
          color: selected ? scheme.primary : scheme.outlineVariant,
          width: selected ? 1.5 : 1,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.all(10),
            child: LayoutBuilder(
              builder: (context, constraints) {
                final largeText =
                    MediaQuery.textScalerOf(context).scale(16) > 22;
                final compact = constraints.maxWidth < 140 && !largeText;
                final image = Semantics(
                  label:
                      "${d['name']} sample artwork. Preview with your product.",
                  button: true,
                  child: InkWell(
                    onTap: w.busy ? null : () => w.onPreview(id),
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(10),
                      child: AspectRatio(
                        aspectRatio: w.channel == 'groups' ? 1 : 9 / 16,
                        child: w.image(id),
                      ),
                    ),
                  ),
                );
                final description = Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      d['name'] as String,
                      style: Theme.of(context).textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    if (!compact) ...[
                      const SizedBox(height: 3),
                      Text(
                        d['collection'] as String,
                        style: Theme.of(context).textTheme.labelSmall?.copyWith(
                          color: scheme.onSurfaceVariant,
                        ),
                      ),
                      const SizedBox(height: 5),
                      Text(
                        d['description'] as String,
                        maxLines: largeText ? null : 2,
                        overflow: largeText ? null : TextOverflow.ellipsis,
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ],
                );
                if (w.channel == 'groups' || largeText) {
                  return Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      if (largeText)
                        SizedBox(height: 220, child: Center(child: image))
                      else
                        image,
                      const SizedBox(height: 10),
                      description,
                    ],
                  );
                }
                return Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SizedBox(width: constraints.maxWidth * .46, child: image),
                    const SizedBox(width: 12),
                    Expanded(child: description),
                  ],
                );
              },
            ),
          ),
          const Divider(height: 1),
          CheckboxListTile(
            key: ValueKey('use-$id'),
            contentPadding: const EdgeInsets.symmetric(horizontal: 2),
            dense: true,
            controlAffinity: ListTileControlAffinity.leading,
            title: const Text(
              'Use for new ads',
              style: TextStyle(fontSize: 12),
            ),
            value: selected,
            onChanged: w.busy ? null : (v) => w.onUse(id, v == true),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 0, 4, 4),
            child: Row(
              children: [
                Expanded(
                  child: TextButton.icon(
                    key: ValueKey('preview-$id'),
                    style: TextButton.styleFrom(
                      padding: const EdgeInsets.symmetric(horizontal: 2),
                      minimumSize: const Size(44, 44),
                    ),
                    onPressed: w.busy ? null : () => w.onPreview(id),
                    icon: const Icon(Icons.visibility_outlined, size: 16),
                    label: const Text(
                      'Preview',
                      style: TextStyle(fontSize: 12),
                    ),
                  ),
                ),
                IconButton(
                  key: ValueKey('compare-$id'),
                  tooltip: w.comparing.contains(id)
                      ? "Remove ${d['name']} from comparison"
                      : "Compare ${d['name']}",
                  onPressed: w.busy ? null : () => w.onCompare(id),
                  icon: Icon(
                    w.comparing.contains(id)
                        ? Icons.check_circle
                        : Icons.compare_outlined,
                    size: 20,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
