import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets('YouTube keeps eligibility separate from upload delivery', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'youtubeManagement') {
        return {
          'youtubeQueue': '1 held',
          'youtubeManagement': {
            'channel': '@shop',
            'appInstalled': true,
            'uploadHeld': true,
            'reviewExpiresAt': 1795453200000,
            'lastVerifiedAt': 0,
          },
        };
      }
      if (call.method == 'amaraSettings') {
        if (call.arguments?['detailsOnly'] == true) {
          throw PlatformException(code: 'DETAILS_UNAVAILABLE');
        }
        return {
          'youtubeEnabled': true,
          'youtubeChannel': '@shop',
          'youtubePolicyState': 'OWNER_REVIEWED',
          'youtubeAudioCleared': true,
        };
      }
      return null;
    });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('YouTube Shorts'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('YouTube Shorts'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('YouTube Shorts'));
    await tester.pumpAndSettle();
    expect(find.text('Eligibility reviewed'), findsOneWidget);
    expect(
      find.text('No verified upload recorded for this channel'),
      findsOneWidget,
    );
    expect(find.text('An earlier upload needs verification'), findsWidgets);
    await tester.pumpWidget(const SizedBox.shrink());
    messenger.setMockMethodCallHandler(channel, null);
  });

  testWidgets('work evidence export requires the visible owner opt-in', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final writes = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings') {
            return {'telemetryOptIn': false};
          }
          if (call.method == 'setAmaraSetting') {
            writes.add(call);
          }
          return true;
        });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Memory & Recovery'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await Scrollable.ensureVisible(
      tester.element(find.text('Memory & Recovery')),
      alignment: 0.25,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Memory & Recovery'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Share work evidence with Cards'));
    final row = find
        .ancestor(
          of: find.text('Share work evidence with Cards'),
          matching: find.byType(Row),
        )
        .first;
    await tester.tap(
      find.descendant(
        of: row,
        matching: find.byWidgetPredicate(
          (w) => w is Switch || w is CupertinoSwitch,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(writes.single.arguments, {'key': 'telemetryOptIn', 'value': true});
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  testWidgets('YouTube has independent controls and truthful activity counts', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final writes = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings') {
            return {
              'youtubeEnabled': false,
              'youtubeChannel': '@sanaa',
              'youtubeIntervalMinutes': 240,
              'youtubeDailyCap': 3,
              'youtubeAudioCleared': false,
              'youtubeStatus': 'Waiting for export',
              'youtubeQueue': '1 pending',
              'moduleStats': {
                'YouTube': {
                  'attempts': 2,
                  'completed': 1,
                  'failed': 0,
                  'held': 1,
                  'verified': 0,
                  'uncertain': 1,
                  'recent': [],
                },
              },
            };
          }
          if (call.method == 'setAmaraSetting') {
            writes.add(call);
          }
          return true;
        });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('YouTube Shorts'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('YouTube Shorts'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('YouTube Shorts'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Enable YouTube Shorts'));
    final toggleRow = find
        .ancestor(
          of: find.text('Enable YouTube Shorts'),
          matching: find.byType(Row),
        )
        .first;
    await tester.tap(
      find.descendant(
        of: toggleRow,
        matching: find.byWidgetPredicate(
          (w) => w is Switch || w is CupertinoSwitch,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(writes.single.arguments, {'key': 'youtubeEnabled', 'value': true});
    await tester.ensureVisible(find.text('Shorts visibility'));
    await tester.tap(find.text('Public'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Private').last);
    await tester.pumpAndSettle();
    expect(writes.last.arguments, {
      'key': 'youtubeVisibility',
      'value': 'Private',
    });
    await tester.ensureVisible(find.text('Made for kids'));
    final audienceRow = find
        .ancestor(of: find.text('Made for kids'), matching: find.byType(Row))
        .first;
    await tester.tap(
      find.descendant(
        of: audienceRow,
        matching: find.byWidgetPredicate(
          (w) => w is Switch || w is CupertinoSwitch,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(writes.last.arguments, {'key': 'youtubeMadeForKids', 'value': true});
    await tester.ensureVisible(find.text('YouTube activity').first);
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('YouTube activity').first);
    await tester.pumpAndSettle();
    await tester.tap(find.text('YouTube activity').first);
    await tester.pumpAndSettle();
    expect(
      find.textContaining('0 verified external actions · 1 uncertain'),
      findsOneWidget,
    );
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
  testWidgets(
    'policy evidence requests native confirmation without releasing settings',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings')
              return {
                'youtubeEnabled': false,
                'youtubePolicyState': 'DETECTED',
              };
            if (call.method == 'viewYouTubePolicyEvidence') {
              calls.add(call.method);
              throw PlatformException(code: 'OWNER_AUTH_NOT_GRANTED');
            }
            if (call.method == 'setAmaraSetting') calls.add(call.method);
            return true;
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('YouTube Shorts'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.ensureVisible(find.text('YouTube Shorts'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('YouTube Shorts'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(
        find.text('Review captured YouTube policy evidence'),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Review captured YouTube policy evidence'));
      await tester.pumpAndSettle();
      expect(calls, ['viewYouTubePolicyEvidence']);
      expect(
        find.text('Evidence was not opened. YouTube remains held.'),
        findsOneWidget,
      );
      await tester.pumpWidget(const SizedBox.shrink());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );
}
