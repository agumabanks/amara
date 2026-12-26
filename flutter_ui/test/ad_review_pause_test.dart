import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets(
    'artwork review pause is visible and changes only ad publication in both directions',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      var paused = true;
      final writes = <MethodCall>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings')
              return {
                'adPublishingHold': paused,
                'whatsAppInboundEnabled': true,
                'whatsAppFollowUpsEnabled': true,
              };
            if (call.method == 'setAmaraSetting') {
              writes.add(call);
              paused = (call.arguments as Map)['value'] as bool;
            }
            return true;
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Pause ad publishing'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('Paused for artwork review'), findsOneWidget);
      final row = find.ancestor(
        of: find.text('Pause ad publishing'),
        matching: find.byType(SwitchListTile),
      );
      final toggle = find.descendant(
        of: row,
        matching: find.byWidgetPredicate(
          (w) => w is Switch || w is CupertinoSwitch,
        ),
      );
      await tester.ensureVisible(toggle);
      await tester.pumpAndSettle();
      await tester.tap(toggle);
      await tester.pumpAndSettle();
      expect(writes.single.arguments, {
        'key': 'adPublishingHold',
        'value': false,
      });
      await tester.ensureVisible(toggle);
      await tester.pumpAndSettle();
      await tester.tap(toggle);
      await tester.pumpAndSettle();
      expect(writes.last.arguments, {'key': 'adPublishingHold', 'value': true});
      expect(writes.length, 2);
      expect(
        find.textContaining(
          'Customer replies and lead follow-ups stay available',
        ),
        findsOneWidget,
      );
      await tester.pumpWidget(const SizedBox.shrink());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );
}
