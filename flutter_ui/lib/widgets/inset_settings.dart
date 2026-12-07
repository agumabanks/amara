import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';

/// Shared inset groups for phone-sized settings and work navigation.
class InsetGroup extends StatelessWidget {
  const InsetGroup({super.key, this.title, required this.children});
  final String? title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      if (title != null)
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 24, 16, 8),
          child: Text(
            title!,
            style: Theme.of(context).textTheme.labelMedium?.copyWith(
              color: Theme.of(context).colorScheme.onSurfaceVariant,
              letterSpacing: .5,
            ),
          ),
        ),
      Material(
        color: Theme.of(context).brightness == Brightness.dark
            ? const Color(0xFF1C1C1E)
            : Colors.white,
        borderRadius: BorderRadius.circular(14),
        clipBehavior: Clip.antiAlias,
        child: Column(
          children: [
            for (var i = 0; i < children.length; i++) ...[
              if (i > 0)
                Divider(
                  height: 1,
                  indent: 58,
                  color: Theme.of(
                    context,
                  ).colorScheme.onSurface.withValues(alpha: .10),
                ),
              children[i],
            ],
          ],
        ),
      ),
    ],
  );
}

class SettingsDestinationRow extends StatelessWidget {
  const SettingsDestinationRow({
    super.key,
    required this.title,
    required this.icon,
    required this.color,
    required this.onTap,
    this.subtitle,
    this.value,
  });
  final String title;
  final String? subtitle;
  final String? value;
  final IconData icon;
  final Color color;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => ListTile(
    minVerticalPadding: 12,
    leading: Container(
      width: 30,
      height: 30,
      decoration: BoxDecoration(
        color: color,
        borderRadius: BorderRadius.circular(7),
      ),
      child: Icon(icon, size: 19, color: Colors.white),
    ),
    title: Text(
      title,
      style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w500),
    ),
    subtitle: subtitle == null ? null : Text(subtitle!),
    trailing: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (value != null)
          Padding(
            padding: const EdgeInsets.only(right: 6),
            child: Text(value!, style: Theme.of(context).textTheme.labelMedium),
          ),
        const Icon(Icons.chevron_right, size: 20),
      ],
    ),
    onTap: onTap,
  );
}

/// A time choice is committed only with Done; dismissing keeps the saved value.
Future<TimeOfDay?> showSettingsTimePicker({
  required BuildContext context,
  required TimeOfDay initialTime,
}) async {
  final now = DateTime.now();
  var selected = DateTime(
    now.year,
    now.month,
    now.day,
    initialTime.hour,
    initialTime.minute,
  );
  final chosen = await showCupertinoModalPopup<DateTime>(
    context: context,
    builder: (c) => CupertinoPopupSurface(
      child: SafeArea(
        top: false,
        child: SizedBox(
          height: 280,
          child: Column(
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  CupertinoButton(
                    onPressed: () => Navigator.pop(c),
                    child: const Text('Cancel'),
                  ),
                  CupertinoButton(
                    onPressed: () => Navigator.pop(c, selected),
                    child: const Text('Done'),
                  ),
                ],
              ),
              Expanded(
                child: CupertinoDatePicker(
                  mode: CupertinoDatePickerMode.time,
                  initialDateTime: selected,
                  use24hFormat: true,
                  onDateTimeChanged: (value) => selected = value,
                ),
              ),
            ],
          ),
        ),
      ),
    ),
  );
  return chosen == null ? null : TimeOfDay.fromDateTime(chosen);
}
