import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/daily_posting_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final config = {
    'daily_min': 40,
    'daily_max': 50,
    'daily_ceiling': 50,
    'quiet_start': '23:00',
    'quiet_end': '06:00',
    'hour_weights': List<double>.filled(24, 1),
    'min_gap_minutes': 8,
    'hourly_cap': 5,
    'failure_keep_fraction': 0.5,
    'pause_after_failures': 3,
    'timezone': 'Africa/Kampala',
  };
  testWidgets(
    'opening does not opt in and explicit save binds account and shop',
    (tester) async {
      final saves = <Map<dynamic, dynamic>>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'getDailyPostingSchedule') {
              return {
                'platform': 'tiktok',
                'account': '@soko24',
                'shop': '319:37',
                'mode': 'fixed',
                'config': jsonEncode(config),
                'days': '[]',
              };
            }
            if (call.method == 'saveDailyPostingSchedule') {
              saves.add(call.arguments as Map);
              return true;
            }
            return null;
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(
        const MaterialApp(home: DailyPostingScreen(platform: 'tiktok')),
      );
      await tester.pumpAndSettle();
      expect(saves, isEmpty);
      expect(find.text('Posts per day'), findsOneWidget);
      expect(find.textContaining('Up to 85 fit these limits'), findsOneWidget);
      expect(find.textContaining('at least 8 min'), findsOneWidget);
      await tester.tap(find.byType(DropdownButtonFormField<String>));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Daily plan').last);
      await tester.pumpAndSettle();
      final save = find.text('Save schedule');
      await tester.ensureVisible(save);
      await tester.tap(save);
      await tester.pumpAndSettle();
      expect(saves.single['mode'], 'daily');
      expect(saves.single['account'], '@soko24');
      expect(saves.single['shop'], '319:37');
      expect(jsonDecode(saves.single['config'] as String)['daily_ceiling'], 50);
    },
  );
  testWidgets(
    'invalid range prevents native mutation and native errors are visible',
    (tester) async {
      var saves = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'getDailyPostingSchedule') {
              return {
                'platform': 'tiktok',
                'account': '@soko24',
                'shop': '319:37',
                'mode': 'fixed',
                'config': jsonEncode(config),
                'days': '[]',
              };
            }
            if (call.method == 'saveDailyPostingSchedule') {
              saves++;
              throw PlatformException(
                code: 'POSTING_PLAN_SAVE',
                message: 'Shop changed',
              );
            }
            return null;
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(
        const MaterialApp(home: DailyPostingScreen(platform: 'tiktok')),
      );
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const ValueKey('daily_max')), '80');
      final save = find.text('Save schedule');
      await tester.ensureVisible(save);
      await tester.tap(save);
      await tester.pumpAndSettle();
      expect(saves, 0);
      expect(find.text('Minimum ≤ maximum ≤ ceiling.'), findsOneWidget);
      await tester.ensureVisible(find.byKey(const ValueKey('daily_max')));
      await tester.enterText(find.byKey(const ValueKey('daily_max')), '50');
      await tester.ensureVisible(save);
      await tester.tap(save);
      await tester.pumpAndSettle();
      expect(saves, 1);
      expect(find.textContaining('Shop changed'), findsOneWidget);
    },
  );
}
