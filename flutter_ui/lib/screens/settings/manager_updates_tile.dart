import 'package:flutter/material.dart';

/// An unreadable private store is unknown, never an empty handoff queue.
class ManagerUpdatesTile extends StatelessWidget {
  const ManagerUpdatesTile({super.key, this.updates, this.unavailable = false, this.loading = false});
  final List<String>? updates;
  final bool unavailable, loading;
  @override Widget build(BuildContext context) {
    final known = updates != null && !unavailable && !loading;
    final status = loading ? 'Checking saved updates…' : unavailable
        ? 'Updates unavailable. Existing cases have not been cleared.' : updates == null
        ? 'Updates not checked yet.' : '${updates!.length} saved updates';
    return ListTile(contentPadding: EdgeInsets.zero, title: const Text('Saved manager updates'),
      subtitle: Text(status), onTap: () => showDialog<void>(context: context, builder: (ctx) => AlertDialog(
        title: const Text('Manager updates'), content: SingleChildScrollView(child: Text(
          !known ? 'Saved updates could not be verified. This does not mean there are no pending cases. Refresh the settings details and try again.'
          : updates!.isEmpty ? 'No saved updates.' : updates!.join('\n\n'))),
        actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Close'))],
      )));
  }
}
