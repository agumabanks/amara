import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets('find and open screen lock from the regular Settings tab', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    var locks = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'amaraSettings') return {'amaraOn': true};
      if (call.method == 'capabilityHealth') {
        return {
          'accessibility': true,
          'accessibilityBound': true,
          'screenAwake': true,
          'screenRestAvailable': true,
        };
      }
      if (call.method == 'restScreen') {
        locks++;
        return 'busy';
      }
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).first, 'screen lock');
    await tester.pumpAndSettle();
    await tester.tap(find.text('Device & business'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Phone access'));
    await tester.tap(find.text('Phone access'));
    await tester.pumpAndSettle();
    expect(locks, 0);
    await tester.tap(find.text('Lock & sleep'));
    await tester.pumpAndSettle();
    expect(locks, 1);
    expect(find.textContaining('Amara is using the screen'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });
}
