import 'package:flutter/material.dart';

/// A restrained glass-style surface. No repeated blur layers in a scrolling gallery.
class StudioSurface extends StatelessWidget {
  const StudioSurface({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(14),
  });
  final Widget child;
  final EdgeInsetsGeometry padding;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final dark = theme.brightness == Brightness.dark;
    return DecoratedBox(
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(20),
        border: Border.all(
          color: theme.colorScheme.outlineVariant.withValues(alpha: .55),
        ),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: dark
              ? [const Color(0xFF20352F), const Color(0xFF141C1C)]
              : [const Color(0xFFEAF6F0), const Color(0xFFF6F8F7)],
        ),
      ),
      child: Padding(padding: padding, child: child),
    );
  }
}

class StudioPickItem {
  const StudioPickItem(this.id, this.title, {this.subtitle = ''});
  final String id, title, subtitle;
}

Future<String?> showStudioPicker(
  BuildContext context, {
  required String title,
  required String searchHint,
  required List<StudioPickItem> items,
  String? selected,
  IconData icon = Icons.inventory_2_outlined,
}) => showModalBottomSheet<String>(
  context: context,
  isScrollControlled: true,
  useSafeArea: true,
  showDragHandle: true,
  builder: (_) => _StudioPicker(
    title: title,
    searchHint: searchHint,
    items: items,
    selected: selected,
    icon: icon,
  ),
);

class _StudioPicker extends StatefulWidget {
  const _StudioPicker({
    required this.title,
    required this.searchHint,
    required this.items,
    required this.selected,
    required this.icon,
  });
  final String title, searchHint;
  final List<StudioPickItem> items;
  final String? selected;
  final IconData icon;
  @override
  State<_StudioPicker> createState() => _StudioPickerState();
}

class _StudioPickerState extends State<_StudioPicker> {
  final _search = TextEditingController();
  String _query = '';
  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final media = MediaQuery.of(context);
    final items = widget.items
        .where(
          (row) =>
              '${row.title} ${row.subtitle}'.toLowerCase().contains(_query),
        )
        .toList();
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: EdgeInsets.only(bottom: media.viewInsets.bottom),
      child: SizedBox(
        height:
            (media.size.height -
                media.viewInsets.bottom -
                media.viewPadding.top -
                48) *
            .82,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.only(left: 20, right: 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      widget.title,
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                  ),
                  const CloseButton(),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
              child: TextField(
                key: const ValueKey('studio-picker-search'),
                controller: _search,
                textInputAction: TextInputAction.search,
                decoration: InputDecoration(
                  hintText: widget.searchHint,
                  prefixIcon: const Icon(Icons.search),
                  suffixIcon: _query.isEmpty
                      ? null
                      : IconButton(
                          tooltip: 'Clear search',
                          onPressed: () {
                            _search.clear();
                            setState(() => _query = '');
                          },
                          icon: const Icon(Icons.close),
                        ),
                ),
                onChanged: (value) =>
                    setState(() => _query = value.trim().toLowerCase()),
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 6, 20, 8),
              child: Text(
                '${items.length} ${items.length == 1 ? 'result' : 'results'}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ),
            Expanded(
              child: items.isEmpty
                  ? const Center(
                      child: Text('No matches. Try a different name.'),
                    )
                  : ListView.separated(
                      keyboardDismissBehavior:
                          ScrollViewKeyboardDismissBehavior.onDrag,
                      itemCount: items.length,
                      separatorBuilder: (_, _) =>
                          const Divider(height: 1, indent: 64),
                      itemBuilder: (_, index) {
                        final item = items[index];
                        final chosen = item.id == widget.selected;
                        return ListTile(
                          key: ValueKey('studio-pick-${item.id}'),
                          selected: chosen,
                          leading: Icon(
                            widget.icon,
                            color: chosen
                                ? scheme.primary
                                : scheme.onSurfaceVariant,
                          ),
                          title: Text(item.title),
                          subtitle: item.subtitle.isEmpty
                              ? null
                              : Text(item.subtitle),
                          trailing: chosen
                              ? Icon(Icons.check_circle, color: scheme.primary)
                              : const Icon(Icons.chevron_right),
                          onTap: () => Navigator.pop(context, item.id),
                        );
                      },
                    ),
            ),
          ],
        ),
      ),
    );
  }
}
