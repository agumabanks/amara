import 'package:flutter/material.dart';

/// Show scheduled times separately from the evidence of delivery.
class PromoteDeliveryReport extends StatelessWidget {
  const PromoteDeliveryReport({
    super.key,
    required this.name,
    required this.deliveries,
    required this.groups,
  });

  final String name;
  final List<Map> deliveries;
  final Map<String, String> groups;

  String _label(Object? outcome) => switch (outcome) {
    'VERIFIED' => 'Verified',
    'UNCERTAIN' => 'Needs review',
    'FAILED' => 'Failed',
    'HELD' => 'Held',
    'MISSED' => 'Missed',
    'CANCELLED' => 'Cancelled',
    'PENDING' => 'Pending',
    _ => 'Unknown',
  };

  String _scheduled(BuildContext context, int millis) {
    final at = DateTime.fromMillisecondsSinceEpoch(millis);
    final day = MaterialLocalizations.of(context).formatShortDate(at);
    return '$day · ${TimeOfDay.fromDateTime(at).format(context)}';
  }

  @override
  Widget build(BuildContext context) {
    final byGroup = <String, List<Map>>{};
    for (final ad in deliveries) {
      (byGroup[ad['targetId'] as String] ??= []).add(ad);
    }
    return SafeArea(
      top: false,
      child: ListView(
        shrinkWrap: true,
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 24),
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  name,
                  style: Theme.of(context).textTheme.titleLarge,
                ),
              ),
              IconButton(
                tooltip: 'Close report',
                onPressed: () => Navigator.pop(context),
                icon: const Icon(Icons.close),
              ),
            ],
          ),
          const Text(
            'Delivery by group',
            style: TextStyle(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 8),
          const Text(
            'Times show when each ad was scheduled. Only confirmed deliveries count as verified.',
          ),
          const SizedBox(height: 12),
          for (final group in byGroup.entries)
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: Text(groups[group.key] ?? 'Unavailable group'),
              subtitle: Text(
                '${group.value.where((ad) => ad['outcome'] == 'VERIFIED').length} of ${group.value.length} verified',
              ),
              initiallyExpanded: byGroup.length == 1,
              children: [
                for (final ad in group.value)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(
                      'Ad ${(ad['index'] as int) + 1} · ${_label(ad['outcome'])}',
                    ),
                    subtitle: Text(
                      _scheduled(context, ad['scheduledAtMillis'] as int),
                    ),
                    leading: Icon(
                      ad['outcome'] == 'VERIFIED'
                          ? Icons.check_circle_outline
                          : ad['outcome'] == 'UNCERTAIN'
                          ? Icons.help_outline
                          : Icons.event_note_outlined,
                    ),
                  ),
              ],
            ),
        ],
      ),
    );
  }
}
