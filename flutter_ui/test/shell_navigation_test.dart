import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/main.dart';
import 'package:sanaa_agent_ui/widgets/inset_settings.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final messenger = TestDefaultBinaryMessengerBinding.instance;
  tearDown(
    () => messenger.defaultBinaryMessenger.setMockMethodCallHandler(
      channel,
      null,
    ),
  );
  testWidgets('Home shortcuts open Chat and Settings in the six-tab shell', (
    tester,
  ) async {
    final calls = <String>[];
    messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
      call,
    ) async {
      calls.add(call.method);
      switch (call.method) {
        case 'autonomousDashboard':
          return {
            'loop': {'running': true, 'ownerOn': true},
            'queue': <String, dynamic>{},
          };
        case 'capabilityHealth':
          return {'accessibilityBound': true};
        case 'operationalHealth':
          return {'accessibilityBound': true};
        case 'amaraSettings':
          return {'amaraOn': true};
        default:
          return null;
      }
    });
    final key = GlobalKey<AppShellState>();
    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData.dark(),
        home: MediaQuery(
          data: const MediaQueryData(disableAnimations: true),
          child: AppShell(key: key),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(calls.contains('missionControl'), false);
    await tester.ensureVisible(find.text('Talk to Amara'));
    await tester.tap(find.text('Talk to Amara'));
    await tester.pumpAndSettle();
    expect(
      tester.widget<CupertinoTabBar>(find.byType(CupertinoTabBar)).currentIndex,
      AppTab.chat.index,
    );
    key.currentState!.switchTab(AppTab.home.index);
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Your preferences'));
    await tester.tap(find.text('Your preferences'));
    await tester.pumpAndSettle();
    expect(
      tester.widget<CupertinoTabBar>(find.byType(CupertinoTabBar)).currentIndex,
      AppTab.settings.index,
    );
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
  testWidgets('time picker cancellation never changes the saved setting', (
    tester,
  ) async {
    TimeOfDay? saved;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () async {
                saved = await showSettingsTimePicker(
                  context: context,
                  initialTime: const TimeOfDay(hour: 9, minute: 30),
                );
              },
              child: const Text('Choose time'),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Choose time'));
    await tester.pumpAndSettle();
    final picker = tester.widget<CupertinoDatePicker>(
      find.byType(CupertinoDatePicker),
    );
    expect(picker.initialDateTime.hour, 9);
    expect(picker.initialDateTime.minute, 30);
    picker.onDateTimeChanged(DateTime(2026, 12, 7, 10, 45));
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(saved, isNull);
  });
}
