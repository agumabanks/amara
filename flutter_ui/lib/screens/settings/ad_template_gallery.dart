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
  Widget build(BuildContext context) {
    final w = widget;
    final scheme = Theme.of(context).colorScheme;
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
    return ListView(
      key: const ValueKey('template-gallery'),
      padding: const EdgeInsets.all(16),
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                'Choose your ad designs',
                style: Theme.of(context).textTheme.titleLarge,
              ),
            ),
            IconButton(
              key: const ValueKey('template-search'),
              tooltip: 'Find a template',
              onPressed: () => setState(() {
                _showSearch = !_showSearch;
                if (!_showSearch) _query = '';
              }),
              icon: const Icon(Icons.search),
            ),
          ],
        ),
        Text(
          '${w.enabled.length} of ${w.templates.length} templates selected · ${w.channel == 'groups' ? 'Square artwork' : 'Portrait artwork & motion'}',
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          dense: true,
          title: const Text('Use this channel for new ads'),
          value: w.channelEnabled,
          onChanged: w.busy ? null : w.onChannel,
        ),
        if (_showSearch) ...[
          TextField(
            autofocus: true,
            decoration: const InputDecoration(
              labelText: 'Find a template',
              prefixIcon: Icon(Icons.search),
            ),
            onChanged: (v) => setState(() => _query = v.trim().toLowerCase()),
          ),
          const SizedBox(height: 8),
        ],
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(
            children: [
              for (final collection in [
                'All',
                'Selected',
                ...w.templates.map((d) => d['collection'] as String).toSet(),
              ])
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ChoiceChip(
                    key: ValueKey('collection-$collection'),
                    label: Text(collection),
                    selected: _collection == collection,
                    onSelected: (_) => setState(() => _collection = collection),
                  ),
                ),
            ],
          ),
        ),
        if (w.channelEnabled && w.enabled.isEmpty)
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 8),
            child: Text(
              'Choose at least one template, or switch this channel off before saving.',
            ),
          ),
        Wrap(
          alignment: WrapAlignment.spaceBetween,
          crossAxisAlignment: WrapCrossAlignment.center,
          spacing: 8,
          children: [
            const Text('Compare 2–3 designs'),
            FilledButton.tonalIcon(
              key: const ValueKey('compare-templates'),
              onPressed: w.busy || w.comparing.length < 2
                  ? null
                  : w.onOpenComparison,
              icon: const Icon(Icons.compare_outlined),
              label: Text('Compare (${w.comparing.length})'),
            ),
          ],
        ),
        const SizedBox(height: 8),
        if (designs.isEmpty)
          const Padding(
            padding: EdgeInsets.all(24),
            child: Text(
              'No matching templates. Try another collection or search.',
            ),
          ),
        LayoutBuilder(
          builder: (context, constraints) {
            final columns = constraints.maxWidth >= 900
                ? 3
                : constraints.maxWidth >= 340 &&
                      MediaQuery.textScalerOf(context).scale(16) <= 21
                ? 2
                : 1;
            final width = (constraints.maxWidth - 12 * (columns - 1)) / columns;
            return Wrap(
              spacing: 12,
              runSpacing: 12,
              children: [
                for (final d in designs)
                  SizedBox(
                    width: width,
                    child: Card(
                      key: ValueKey('template-${d['id']}'),
                      margin: EdgeInsets.zero,
                      clipBehavior: Clip.antiAlias,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(18),
                        side: BorderSide(
                          color: w.enabled.contains(d['id'])
                              ? scheme.primary
                              : scheme.outlineVariant,
                          width: w.enabled.contains(d['id']) ? 2 : 1,
                        ),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          const Padding(
                            padding: EdgeInsets.fromLTRB(12, 8, 12, 6),
                            child: Text(
                              'Sample artwork',
                              style: TextStyle(fontSize: 11),
                            ),
                          ),
                          InkWell(
                            onTap: w.busy
                                ? null
                                : () => w.onPreview(d['id'] as String),
                            child: AspectRatio(
                              aspectRatio: w.channel == 'groups' ? 1 : 9 / 16,
                              child: w.image(d['id'] as String),
                            ),
                          ),
                          Padding(
                            padding: const EdgeInsets.fromLTRB(12, 12, 12, 4),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                if (d['isNew'] == true)
                                  Text(
                                    'NEW · ${d['collection']}',
                                    style: TextStyle(
                                      color: scheme.primary,
                                      fontSize: 11,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                Text(
                                  d['name'] as String,
                                  style: Theme.of(context).textTheme.titleMedium
                                      ?.copyWith(fontWeight: FontWeight.w700),
                                ),
                                const SizedBox(height: 4),
                                Text(
                                  d['description'] as String,
                                  style: Theme.of(context).textTheme.bodySmall,
                                ),
                              ],
                            ),
                          ),
                          CheckboxListTile(
                            key: ValueKey('use-${d['id']}'),
                            contentPadding: const EdgeInsets.symmetric(
                              horizontal: 8,
                            ),
                            dense: true,
                            controlAffinity: ListTileControlAffinity.leading,
                            title: const Text('Use for new ads'),
                            value: w.enabled.contains(d['id']),
                            onChanged: w.busy
                                ? null
                                : (v) => w.onUse(d['id'] as String, v == true),
                          ),
                          Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 4),
                            child: Row(
                              children: [
                                Expanded(
                                  child: TextButton(
                                    onPressed: w.busy
                                        ? null
                                        : () => w.onPreview(d['id'] as String),
                                    child: const Text('Preview design'),
                                  ),
                                ),
                                IconButton(
                                  key: ValueKey('compare-${d['id']}'),
                                  tooltip: w.comparing.contains(d['id'])
                                      ? 'Remove ${d['name']} from comparison'
                                      : 'Compare ${d['name']}',
                                  isSelected: w.comparing.contains(d['id']),
                                  icon: const Icon(Icons.compare_outlined),
                                  selectedIcon: const Icon(Icons.check_circle),
                                  onPressed: w.busy
                                      ? null
                                      : () => w.onCompare(d['id'] as String),
                                ),
                              ],
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
              ],
            );
          },
        ),
        const SizedBox(height: 16),
        const Text(
          'Stories and Instagram reuse their verified source artwork. Ad Studio does not change an ad that has already been attempted.',
        ),
      ],
    );
  }
}
