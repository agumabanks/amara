import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets('own-ad replies have a visible independent owner permission', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final writes = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings') {
            return {
              'tikTokNotificationRepliesEnabled': false,
              'tikTokCommentsEnabled': true,
            };
          }
          if (call.method == 'setAmaraSetting') writes.add(call);
          return true;
        });
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('TikTok'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('TikTok'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('TikTok'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Reply to questions on my ads'));
    final row = find
        .ancestor(
          of: find.text('Reply to questions on my ads'),
          matching: find.byType(Row),
        )
        .first;
    final toggle = find.descendant(
      of: row,
      matching: find.byWidgetPredicate(
        (w) => w is Switch || w is CupertinoSwitch,
      ),
    );
    expect(tester.widget<CupertinoSwitch>(toggle).value, isFalse);
    await tester.tap(toggle);
    await tester.pumpAndSettle();
    expect(writes.single.arguments, {
      'key': 'tikTokNotificationRepliesEnabled',
      'value': true,
    });
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
