import 'package:flutter/material.dart';
import '../bridge/agent_channel.dart';

class YouTubePolicyReviewTile extends StatefulWidget {
  const YouTubePolicyReviewTile({
    super.key,
    required this.channel,
    required this.onReviewed,
  });
  final String channel;
  final VoidCallback onReviewed;

  @override
  State<YouTubePolicyReviewTile> createState() =>
      _YouTubePolicyReviewTileState();
}

class _YouTubePolicyReviewTileState extends State<YouTubePolicyReviewTile> {
  bool _busy = false;

  Future<void> _review() async {
    setState(() => _busy = true);
    final channel = widget.channel;
    try {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: const Text('Confirm YouTube upload eligibility'),
          content: Text(
            'Check $channel in YouTube or YouTube Studio first. '
            'Confirm that this channel has no current upload restrictions. '
            'Your screen lock will be required to record this review for 24 hours. '
            'Future scheduled work can then become eligible. Old parked uploads stay held.',
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('I checked: no restrictions'),
            ),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
      await AgentChannel.reviewYouTubePolicy(channel);
      if (!mounted) return;
      widget.onReviewed();
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Review recorded. Future eligible work can resume; old parked uploads stay held.',
          ),
        ),
      );
    } catch (_) {
      if (mounted)
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
              'Review was not recorded. YouTube remains held; check the channel and try again.',
            ),
          ),
        );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => ListTile(
    title: const Text('Review YouTube upload eligibility'),
    subtitle: Text(
      widget.channel.isEmpty
          ? 'Choose the destination channel first.'
          : 'Confirm ${widget.channel} has no current upload restrictions. Screen lock required; review lasts 24 hours.',
    ),
    trailing: _busy
        ? const SizedBox(
            width: 24,
            height: 24,
            child: CircularProgressIndicator(strokeWidth: 2),
          )
        : const Icon(Icons.verified_user_outlined),
    onTap: _busy || widget.channel.isEmpty ? null : _review,
  );
}
