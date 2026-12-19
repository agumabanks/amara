import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// Visible only while a regular WhatsApp sign-in incident is open.
class WhatsAppSessionReviewTile extends StatefulWidget {
  const WhatsAppSessionReviewTile({super.key, required this.onReviewed});
  final VoidCallback onReviewed;

  @override
  State<WhatsAppSessionReviewTile> createState() =>
      _WhatsAppSessionReviewTileState();
}

class _WhatsAppSessionReviewTileState extends State<WhatsAppSessionReviewTile> {
  bool _busy = false;

  Future<void> _review() async {
    setState(() => _busy = true);
    try {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: const Text('Confirm the regular WhatsApp account'),
          content: const SingleChildScrollView(
            child: Text(
              'Check the number and intended groups in regular WhatsApp. '
              'Return to Chats, then come back here within five minutes. '
              'Check that Terminal has the correct shop. '
              'Screen lock confirmation lets new eligible work resume. '
              'Earlier work stays held. Reply and audience settings stay unchanged.',
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Keep paused'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('I checked the account'),
            ),
          ],
        ),
      );
      if (!mounted || confirmed != true) return;
      final reviewed = await const MethodChannel(
        'com.sanaa.agent/core',
      ).invokeMethod<bool>('reviewWhatsAppSession', {'accountChecked': true});
      if (reviewed != true) throw StateError('Review unavailable');
      if (!mounted) return;
      widget.onReviewed();
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('WhatsApp account review recorded.')),
      );
    } catch (_) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Review incomplete. Check phone access, screen lock and Terminal. '
            'Open Chats in regular WhatsApp and try again.',
          ),
        ),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => ListTile(
    title: const Text('WhatsApp account check needed'),
    subtitle: const Text(
      'WhatsApp work is held. Sign in to regular WhatsApp, open Chats and tap here to review.',
    ),
    trailing: const Icon(Icons.verified_user_outlined),
    onTap: _busy ? null : _review,
  );
}
