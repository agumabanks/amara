import 'package:flutter/material.dart';

class PublicationEvidenceCard extends StatelessWidget {
  const PublicationEvidenceCard({super.key, required this.evidence});
  final Map? evidence;
  @override
  Widget build(BuildContext context) {
    final data = evidence;
    if (data == null ||
        data['verifiedAtSend'] is! num ||
        data['available'] == false) {
      return const ListTile(
        title: Text('Publication evidence'),
        subtitle: Text(
          'Reporting unavailable. Publication outcomes remain unresolved.',
        ),
      );
    }
    return ListTile(
      title: const Text('Publication evidence · TikTok, YouTube, Instagram'),
      subtitle: Text(
        'Verified at send: ${data['verifiedAtSend']}\n'
        'Verified later: ${data['verifiedByReconciliation']} (public metadata)\n'
        'Still unconfirmed: ${data['unconfirmed']}\n'
        'Failed as recorded: ${data['failedAsRecorded']}\n'
        'Unconfirmed: ${data['historicalUnconfirmed']} historical · ${data['newUnconfirmed']} new · ${data['newAgedUnconfirmed']} new over 45 minutes\n'
        'Cancelled: ${data['cancelled']}\n'
        'This phone’s retained records. Failed does not always mean unpublished. Later evidence does not establish who posted.',
      ),
    );
  }
}
