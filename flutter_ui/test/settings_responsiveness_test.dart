import 'package:flutter/cupertino.dart';
import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final messenger = TestDefaultBinaryMessengerBinding.instance;

  setUp(() {
    messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, null);
  });
  tearDown(() {
    messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, null);
  });

  testWidgets(
    'slow history does not block controls or overwrite owner changes',
    (tester) async {
      final history = Completer<Map<String, dynamic>>();
      var ownerOn = true;
      final reads = <Map>[];
      messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
        call,
      ) async {
        if (call.method == 'amaraSettings') {
          final args = call.arguments as Map;
          reads.add(args);
          if (args['detailsOnly'] == true) return history.future;
          return {'amaraOn': ownerOn};
        }
        if (call.method == 'setAmaraSetting') {
          ownerOn = (call.arguments as Map)['value'] as bool;
          return true;
        }
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      expect(find.byType(TextField), findsOneWidget);
      expect(find.byType(CircularProgressIndicator), findsNothing);
      expect(find.text('Refreshing activity…'), findsOneWidget);
      expect(reads.first['summaryOnly'], true);
      expect(reads.last['detailsOnly'], true);

      await tester.ensureVisible(find.text('Amara is on'));
      final row = find.ancestor(
        of: find.text('Amara is on'),
        matching: find.byType(SwitchListTile),
      );
      await tester.tap(
        find.descendant(
          of: row,
          matching: find.byWidgetPredicate(
            (w) => w is Switch || w is CupertinoSwitch,
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(ownerOn, false);
      expect(find.text('Amara is off'), findsOneWidget);

      // Even an old/incorrect bridge result must not reinstate an owner switch.
      history.complete({'amaraOn': true, 'moduleStats': <String, dynamic>{}});
      await tester.pumpAndSettle();
      expect(find.text('Amara is off'), findsOneWidget);
      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets('a slow activity scan does not hide a ready shop identity', (
    tester,
  ) async {
    final stalled = Completer<Map<String, dynamic>>();
    final sections = <String>[];
    messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
      call,
    ) async {
      if (call.method == 'amaraSettings') {
        final args = call.arguments as Map;
        if (args['detailsOnly'] == true) {
          final key = (args['detailKeys'] as List).single as String;
          sections.add(key);
          if (key == 'moduleStats') return stalled.future;
          if (key == 'terminalShop')
            return {
              'terminalShop': {'verified': true, 'shopName': 'Example shop'},
            };
          return <String, dynamic>{};
        }
        return {'amaraOn': false};
      }
      return <String, dynamic>{};
    });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    expect(sections.toSet(), {
      'publicationEvidence',
      'moduleStats',
      'tiktokCommentInbox',
      'sokoPinStored',
      'terminalShop',
    });
    await tester.scrollUntilVisible(
      find.text('Soko Access'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Soko Access'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Verified: Example shop'), findsOneWidget);
    stalled.complete({});
    await tester.pumpAndSettle();
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets(
    'failed history leaves controls available without invented counts',
    (tester) async {
      messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
        call,
      ) async {
        if (call.method == 'amaraSettings') {
          if ((call.arguments as Map)['detailsOnly'] == true) {
            throw PlatformException(code: 'SETTINGS_READ');
          }
          return {'amaraOn': false};
        }
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Activity details unavailable'), findsOneWidget);
      expect(find.byType(TextField), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Module activity and statistics'),
        300,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.ensureVisible(find.text('Module activity and statistics'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Module activity and statistics'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Activity unavailable. Refresh to try again.').first,
        150,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(
        find.text('Activity unavailable. Refresh to try again.'),
        findsWidgets,
      );
      expect(find.textContaining('0 tasks completed'), findsNothing);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets(
    'failed preferences require retry rather than showing false switches',
    (tester) async {
      var attempts = 0;
      messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
        call,
      ) async {
        if (call.method == 'amaraSettings') {
          if ((call.arguments as Map)['detailsOnly'] == true)
            return <String, dynamic>{};
          attempts++;
          if (attempts == 1) throw PlatformException(code: 'SETTINGS_READ');
          return {'amaraOn': true};
        }
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Could not load settings.'), findsOneWidget);
      expect(
        find.byWidgetPredicate((w) => w is Switch || w is CupertinoSwitch),
        findsNothing,
      );
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.byType(TextField), findsOneWidget);
      expect(attempts, 2);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets('periodic preference refresh does not repeatedly scan history', (
    tester,
  ) async {
    var summaries = 0;
    var details = 0;
    messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
      call,
    ) async {
      if (call.method == 'amaraSettings') {
        if ((call.arguments as Map)['detailsOnly'] == true) {
          details++;
          return <String, dynamic>{};
        }
        summaries++;
        return {'amaraOn': false};
      }
      return <String, dynamic>{};
    });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.pump(const Duration(seconds: 15));
    await tester.pumpAndSettle();
    expect(summaries, 2);
    expect(details, 5);
    await tester.pumpWidget(const SizedBox.shrink());
  });
  testWidgets(
    'stalled history times out and late result cannot replace retry',
    (tester) async {
      final stalled = Completer<Map<String, dynamic>>();
      var details = 0;
      messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
        call,
      ) async {
        if (call.method == 'amaraSettings') {
          if ((call.arguments as Map)['detailsOnly'] == true) {
            details++;
            if (details == 1) return stalled.future;
            return {'moduleStats': <String, dynamic>{}};
          }
          return {'amaraOn': false};
        }
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Refreshing activity…'), findsOneWidget);
      await tester.pump(const Duration(seconds: 11));
      await tester.pumpAndSettle();
      expect(find.text('Activity details unavailable'), findsOneWidget);
      expect(find.text('Amara is off'), findsOneWidget);
      await tester.tap(find.byTooltip('Refresh settings'));
      await tester.pumpAndSettle();
      expect(details, 10);
      expect(find.text('Activity details unavailable'), findsNothing);
      expect(find.text('Refreshing activity…'), findsNothing);
      stalled.complete({
        'amaraOn': true,
        'moduleStats': {'poisoned_late_value': true},
      });
      await tester.pumpAndSettle();
      expect(find.text('Amara is off'), findsOneWidget);
      expect(find.text('Activity details unavailable'), findsNothing);
      expect(details, 10);
      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );
  for (final fail in [false, true]) {
    testWidgets('activity completion preserves panel position: failure=$fail', (
      tester,
    ) async {
      final details = Completer<Map<String, dynamic>>();
      var writes = 0;
      messenger.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
        call,
      ) async {
        if (call.method == 'amaraSettings') {
          if ((call.arguments as Map)['detailsOnly'] == true)
            return details.future;
          return {'amaraOn': false};
        }
        if (call.method == 'setAmaraSetting') writes++;
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Soko Access'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      final before = tester.getTopLeft(find.text('Soko Access')).dy;
      if (fail) {
        details.completeError(PlatformException(code: 'SETTINGS_READ'));
      } else {
        details.complete(<String, dynamic>{});
      }
      await tester.pumpAndSettle();
      expect(tester.getTopLeft(find.text('Soko Access')).dy, before);
      expect(writes, 0);
      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox.shrink());
    });
  }
}
