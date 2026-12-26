import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/manager_updates_section.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Widget section(String? scope, {bool active = true}) => MaterialApp(
    home: Scaffold(
      body: ManagerUpdatesSection(
        active: active,
        scopeHint: scope,
        refreshGeneration: 0,
      ),
    ),
  );

  testWidgets(
    'saved cases remain readable when unrelated details stall then fail',
    (tester) async {
      final details = Completer<Map<String, dynamic>>();
      var writes = 0;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'amaraSettings') {
          if ((call.arguments as Map)['detailsOnly'] == true)
            return details.future;
          return {'amaraOn': false, 'managerUpdatesScope': 'scope-a'};
        }
        if (call.method == 'scopedManagerUpdates') {
          return {
            'scope': 'scope-a',
            'updates': ['ASK-SYNTHETIC: waiting for a human answer.'],
          };
        }
        if (call.method == 'setAmaraSetting') writes++;
        return <String, dynamic>{};
      });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('WhatsApp Autopilot'),
        300,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('WhatsApp Autopilot'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Manager reports'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.ensureVisible(find.text('Manager reports'));
      await tester.tap(find.text('Manager reports'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Saved manager updates'),
        300,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('1 saved updates'), findsOneWidget);
      details.completeError(PlatformException(code: 'UNRELATED_DETAILS'));
      await tester.pumpAndSettle();
      expect(find.text('1 saved updates'), findsOneWidget);
      await tester.tap(find.text('Saved manager updates'));
      await tester.pumpAndSettle();
      expect(find.textContaining('ASK-SYNTHETIC'), findsOneWidget);
      expect(writes, 0);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets('only a scoped successful empty read shows zero', (tester) async {
    var calls = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'scopedManagerUpdates');
      calls++;
      return {'scope': 'scope-a', 'updates': <String>[]};
    });
    await tester.pumpWidget(section(null));
    await tester.pumpAndSettle();
    expect(calls, 0);
    expect(find.text('0 saved updates'), findsNothing);
    await tester.pumpWidget(section('scope-a'));
    await tester.pumpAndSettle();
    expect(calls, 1);
    expect(find.text('0 saved updates'), findsOneWidget);
  });

  for (final response in [
    null,
    {
      'scope': 'wrong-business',
      'updates': ['private other-business row'],
    },
    {
      'scope': 'scope-a',
      'updates': [42],
    },
    PlatformException(code: 'READ', message: 'private store error'),
  ]) {
    testWidgets('unconfirmed manager snapshot never becomes empty: $response', (
      tester,
    ) async {
      messenger.setMockMethodCallHandler(channel, (_) async {
        if (response is PlatformException) throw response;
        return response;
      });
      await tester.pumpWidget(section('scope-a'));
      await tester.pumpAndSettle();
      expect(find.text('0 saved updates'), findsNothing);
      expect(find.textContaining('Updates unavailable.'), findsOneWidget);
      expect(find.textContaining('private'), findsNothing);
    });
  }

  testWidgets('late old business response cannot replace current business', (
    tester,
  ) async {
    final old = Completer<Map<String, dynamic>>();
    var calls = 0;
    messenger.setMockMethodCallHandler(channel, (_) async {
      if (++calls == 1) return old.future;
      return {
        'scope': 'scope-b',
        'updates': ['current synthetic business case'],
      };
    });
    await tester.pumpWidget(section('scope-a'));
    await tester.pumpAndSettle();
    await tester.pumpWidget(section('scope-b'));
    await tester.pumpAndSettle();
    old.complete({
      'scope': 'scope-a',
      'updates': ['private old business case'],
    });
    await tester.pumpAndSettle();
    await tester.tap(find.text('Saved manager updates'));
    await tester.pumpAndSettle();
    expect(find.text('current synthetic business case'), findsOneWidget);
    expect(find.text('private old business case'), findsNothing);
  });

  testWidgets('timeout retry is a read and late result cannot overwrite it', (
    tester,
  ) async {
    final old = Completer<Map<String, dynamic>>();
    var calls = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'scopedManagerUpdates');
      if (++calls == 1) return old.future;
      return {'scope': 'scope-a', 'updates': <String>[]};
    });
    await tester.pumpWidget(section('scope-a'));
    await tester.pumpAndSettle();
    await tester.pump(const Duration(seconds: 11));
    await tester.pumpAndSettle();
    expect(find.text('0 saved updates'), findsNothing);
    await tester.tap(find.text('Check saved updates again'));
    await tester.pumpAndSettle();
    expect(find.text('0 saved updates'), findsOneWidget);
    old.complete({
      'scope': 'scope-a',
      'updates': ['late stale case'],
    });
    await tester.pumpAndSettle();
    expect(find.text('0 saved updates'), findsOneWidget);
    expect(calls, 2);
  });
}
