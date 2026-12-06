import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets(
    'Instagram detects the profile without manual account entry and has its own switch',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final writes = <MethodCall>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings')
              return {
                'instagramEnabled': false,
                'instagramAccount': '',
                'instagramMode': 'auto',
                'instagramStatus': 'Waiting for account detection',
              };
            if (call.method == 'setAmaraSetting') writes.add(call);
            return true;
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Instagram'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.ensureVisible(find.text('Instagram'));
      await tester.ensureVisible(find.text('Instagram'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Instagram'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Enable Instagram'));
      final row = find
          .ancestor(
            of: find.text('Enable Instagram'),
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
      expect(writes.single.arguments, {
        'key': 'instagramEnabled',
        'value': true,
      });
      expect(
        find.text('Detected from the signed-in profile when enabled'),
        findsOneWidget,
      );
      expect(find.text('Instagram username'), findsNothing);
      await tester.ensureVisible(find.text('Publication format'));
      await tester.tap(find.text('Match source'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Reel').last);
      await tester.pumpAndSettle();
      expect(writes.last.arguments, {'key': 'instagramMode', 'value': 'reel'});
      await tester.pumpWidget(const SizedBox.shrink());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );
}
