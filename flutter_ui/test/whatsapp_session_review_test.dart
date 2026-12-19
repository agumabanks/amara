import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/whatsapp_session_review_tile.dart';

void main() {
  testWidgets('review requires account confirmation and native success', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    var authorized = false;
    var reviews = 0;
    final calls = <MethodCall>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      return authorized;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: WhatsAppSessionReviewTile(onReviewed: () => reviews++),
        ),
      ),
    );
    Future<void> act(String choice) async {
      await tester.tap(find.text('WhatsApp account check needed'));
      await tester.pumpAndSettle();
      await tester.tap(find.text(choice));
      await tester.pumpAndSettle();
    }

    await act('Keep paused');
    expect(calls, isEmpty);
    await act('I checked the account');
    expect(reviews, 0);
    authorized = true;
    await act('I checked the account');
    expect(reviews, 1);
    expect(calls, hasLength(2));
    for (final call in calls) {
      expect(call.method, 'reviewWhatsAppSession');
      expect(call.arguments, {'accountChecked': true});
    }
  });
}
