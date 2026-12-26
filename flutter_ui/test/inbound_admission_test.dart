import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/work/work_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  testWidgets('retained input is shown as waiting or review, never delivery', (
    tester,
  ) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'autonomousDashboard')
            return {
              'queue': {
                'inboundAdmission': {'waiting': 2, 'needsReview': 1},
                'inboundAdmissionReviews': [
                  {
                    'key': 'old',
                    'conversation': 'Customer',
                    'message': 'By 11',
                    'reason': 'Original request expired; review required',
                  },
                ],
              },
            };
          return <String, dynamic>{};
        });
    await tester.pumpWidget(const MaterialApp(home: WorkScreen()));
    await tester.pump(const Duration(milliseconds: 100));
    await tester.tap(find.textContaining('Attention').first);
    await tester.pumpAndSettle();
    expect(find.text('2 incoming messages waiting'), findsOneWidget);
    expect(
      find.text('Saved for when queue space opens. No reply has been sent.'),
      findsOneWidget,
    );
    expect(find.text('Older incoming messages (1)'), findsOneWidget);
    expect(
      find.text('Check the conversation. No automatic reply is queued.'),
      findsOneWidget,
    );
    expect(find.textContaining('delivered'), findsNothing);
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
