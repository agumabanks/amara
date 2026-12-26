import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets(
    'shared cycle supports 19 minutes, quieter intervals and the daily target',
    (tester) async {
      tester.view.physicalSize = const Size(360, 800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      const channel = MethodChannel('com.sanaa.agent/core');
      final writes = <MethodCall>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings')
              return <String, dynamic>{
                'amaraOn': true,
                'tikTokEnabled': true,
                'tikTokIntervalMinutes': 19,
                'businessActivityCycleEnabled': true,
                'youtubeEnabled': true,
                'youtubeChannel': '@soko24-co',
                'youtubeAudioCleared': true,
                'youtubeIntervalMinutes': 38,
                'youtubeDailyCap': 75,
              };
            if (call.method == 'setAmaraSetting') writes.add(call);
            return true;
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('TikTok'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('TikTok'));
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      await tester.scrollUntilVisible(
        find.text('Posting interval'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(find.text('19 min'), findsOneWidget);
      await tester.tap(find.byTooltip('Back to settings'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('YouTube Shorts'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('YouTube Shorts'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Shared cycle interval'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(find.text('Follows TikTok: 38 min'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Daily Shorts cap'),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      expect(writes, isEmpty);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );
}
