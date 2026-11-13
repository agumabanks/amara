import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/youtube_policy_review_tile.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');

  testWidgets('cancelling the review never requests owner authorization', (
    tester,
  ) async {
    final calls = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls.add(call);
          return <String, dynamic>{};
        });
    addTearDown(
      () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null),
    );
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: YouTubePolicyReviewTile(
            channel: '@synthetic_channel',
            onReviewed: () => fail('Review was cancelled'),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Review YouTube upload eligibility'));
    // The tile stays busy while confirmation is open, so its progress
    // indicator intentionally keeps scheduling frames behind the dialog.
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.byType(AlertDialog), findsOneWidget);
    expect(find.textContaining('@synthetic_channel').last, findsOneWidget);
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(calls, isEmpty);
  });

  testWidgets(
    'explicit confirmation requests native review and refreshes only on acknowledgement',
    (tester) async {
      final calls = <MethodCall>[];
      var reviewed = 0;
      var failReview = true;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call);
            if (failReview)
              throw PlatformException(code: 'OWNER_AUTH_NOT_GRANTED');
            return {'reviewRecorded': true, 'parkedJobsReleased': false};
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: YouTubePolicyReviewTile(
              channel: '@synthetic_channel',
              onReviewed: () => reviewed++,
            ),
          ),
        ),
      );
      Future<void> confirm() async {
        await tester.tap(find.text('Review YouTube upload eligibility'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.byType(AlertDialog), findsOneWidget);
        await tester.tap(find.text('I checked: no restrictions'));
        await tester.pumpAndSettle();
      }

      await confirm();
      expect(reviewed, 0);
      expect(find.textContaining('YouTube remains held'), findsOneWidget);
      failReview = false;
      await confirm();
      expect(reviewed, 1);
      expect(calls.last.method, 'reviewYouTubePolicy');
      expect(calls.last.arguments, {
        'channel': '@synthetic_channel',
        'noRestrictionsConfirmed': true,
      });
    },
  );
}
