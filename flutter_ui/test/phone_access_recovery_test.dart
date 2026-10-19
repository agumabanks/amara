import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/permissions/phone_access_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  testWidgets(
    'enabled but disconnected guides repair and confirms live recovery',
    (tester) async {
      var bound = false;
      var opened = false;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'capabilityHealth') {
              return {'accessibility': true, 'accessibilityBound': bound};
            }
            if (call.method == 'openAccessibility') opened = true;
            return null;
          });
      await tester.pumpWidget(const MaterialApp(home: PhoneAccessScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Phone control disconnected'), findsOneWidget);
      expect(
        find.textContaining('Turn its service off, then on'),
        findsOneWidget,
      );
      await tester.tap(find.text('Open Accessibility settings'));
      await tester.pump();
      expect(opened, isTrue);
      expect(find.text('Phone control connected'), findsNothing);
      bound = true;
      await tester.pump(const Duration(seconds: 2));
      await tester.pump();
      expect(find.text('Phone control connected'), findsOneWidget);
      expect(find.text('Phone control disconnected'), findsNothing);
      await tester.pumpWidget(const SizedBox());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );

  testWidgets('failed health check offers retry instead of stale success', (
    tester,
  ) async {
    var fail = true;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (fail) throw PlatformException(code: 'unavailable');
          return {'accessibility': false, 'accessibilityBound': false};
        });
    await tester.pumpWidget(const MaterialApp(home: PhoneAccessScreen()));
    await tester.pumpAndSettle();
    expect(find.text('Phone access check unavailable'), findsOneWidget);
    fail = false;
    await tester.tap(find.text('Check again'));
    await tester.pumpAndSettle();
    expect(find.text('Set up phone control'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
