import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets('owner can choose the WhatsApp reply wait', (tester) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final calls = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls.add(call);
          if (call.method == 'amaraSettings') {
            return <String, Object>{'whatsAppReplyDelaySeconds': 30};
          }
          return true;
        });

    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('WhatsApp Autopilot'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await Scrollable.ensureVisible(
      tester.element(find.text('WhatsApp Autopilot')),
      alignment: 0.25,
    );
    await tester.pumpAndSettle();
    expect(find.text('WhatsApp Autopilot').hitTestable(), findsOneWidget);
    await tester.tap(find.text('WhatsApp Autopilot'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Customer replies and contacts'),
      180,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('Customer replies and contacts'));
    await tester.tap(find.text('Customer replies and contacts'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Reply wait'));
    expect(find.text('30 sec'), findsOneWidget);
    await tester.ensureVisible(find.text('30 sec'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('30 sec'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('1 min').last);
    await tester.pumpAndSettle();
    expect(
      calls
          .where((call) => call.method == 'setAmaraSetting')
          .any(
            (call) =>
                call.arguments is Map &&
                (call.arguments as Map)['key'] == 'whatsAppReplyDelaySeconds' &&
                (call.arguments as Map)['value'] == 60,
          ),
      isTrue,
    );

    await tester.pumpWidget(const SizedBox());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
