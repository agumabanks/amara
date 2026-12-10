import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/bridge/agent_channel.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';
import 'package:sanaa_agent_ui/screens/home/home_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  TestWidgetsFlutterBinding.ensureInitialized();
  testWidgets('Home status does not wait for slow market research', (
    tester,
  ) async {
    final market = Completer<Map<String, dynamic>>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'marketDashboard') return market.future;
          if (call.method == 'autonomousDashboard') {
            return {
              'loop': {'running': true, 'ownerOn': true},
            };
          }
          if (call.method == 'capabilityHealth') {
            return {'accessibilityBound': true};
          }
          return <String, dynamic>{};
        });
    await tester.pumpWidget(
      MaterialApp(
        home: MediaQuery(
          data: const MediaQueryData(disableAnimations: true),
          child: const HomeScreen(),
        ),
      ),
    );
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('Amara is on'), findsOneWidget);
    expect(find.text('Checking Amara'), findsNothing);
    market.complete({});
    await tester.pump();
    await tester.pumpWidget(const SizedBox.shrink());
  });
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );

  testWidgets('settings shell renders before a slow native read finishes', (
    tester,
  ) async {
    final initial = Completer<Map<String, dynamic>>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings') {
            return (call.arguments as Map)['includeDetails'] == false
                ? initial.future
                : <String, dynamic>{};
          }
          return <String, dynamic>{};
        });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    expect(find.text('Settings'), findsOneWidget);
    expect(find.byType(SwitchListTile), findsWidgets);
    expect(find.byType(CircularProgressIndicator), findsNothing);
    initial.complete({'amaraOn': true});
    await tester.pump();
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets(
    'power changes immediately and a slow details read cannot turn it back on',
    (tester) async {
      final details = Completer<Map<String, dynamic>>();
      final save = Completer<bool>();
      var baseReads = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings') {
              if ((call.arguments as Map)['includeDetails'] == false) {
                baseReads++;
                return {'amaraOn': true};
              }
              return details.future;
            }
            if (call.method == 'setAmaraSetting') return save.future;
            return <String, dynamic>{};
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pump();
      final power = find.ancestor(
        of: find.text('Amara is on'),
        matching: find.byType(SwitchListTile),
      );
      await tester.tap(
        find.descendant(of: power, matching: find.byType(Switch)),
      );
      await tester.pump();
      expect(find.text('Amara is off'), findsOneWidget);
      expect(find.text('Saving your choice…'), findsOneWidget);
      details.complete({'amaraOn': true});
      await tester.pump();
      expect(find.text('Amara is off'), findsOneWidget);
      save.complete(true);
      await tester.pump();
      expect(find.text('Amara is off'), findsOneWidget);
      expect(baseReads, 1);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets(
    'failed power save restores the confirmed value and tells the owner',
    (tester) async {
      final save = Completer<bool>();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings') return {'amaraOn': true};
            if (call.method == 'setAmaraSetting') return save.future;
            return <String, dynamic>{};
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pump();
      final power = find.ancestor(
        of: find.text('Amara is on'),
        matching: find.byType(SwitchListTile),
      );
      await tester.tap(
        find.descendant(of: power, matching: find.byType(Switch)),
      );
      await tester.pump();
      save.complete(false);
      await tester.pump();
      expect(find.text('Amara is on'), findsOneWidget);
      expect(
        find.textContaining('Could not save this setting'),
        findsOneWidget,
      );
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  test(
    'settings cache ignores an old read after an acknowledged power change',
    () async {
      final old = Completer<Map<String, dynamic>>();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings') return old.future;
            return true;
          });
      final read = AgentChannel.amaraSettings(includeDetails: false);
      await AgentChannel.setAmaraSetting('amaraOn', false);
      old.complete({'amaraOn': true});
      expect((await read)['amaraOn'], false);
    },
  );
}
