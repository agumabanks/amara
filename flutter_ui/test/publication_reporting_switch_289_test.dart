import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import '../lib/screens/settings/settings_screen.dart';

void main() {
  testWidgets(
    'Owner reporting switch persists choice and unavailable never renders zero',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      var enabled = true;
      final choices = <bool>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'setPublicationReportingEnabled') {
              enabled = (call.arguments as Map)['enabled'] as bool;
              choices.add(enabled);
              return enabled;
            }
            if (call.method == 'amaraSettings') {
              return {
                'publicationReportingEnabled': enabled,
                'publicationEvidence': {'available': false},
              };
            }
            if (call.method == 'checkAppUpdate')
              return {'status': 'unavailable'};
            return <String, dynamic>{};
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      final section = find.text('YouTube Shorts');
      await tester.scrollUntilVisible(
        section,
        400,
        scrollable: find.byType(Scrollable).first,
        maxScrolls: 40,
      );
      await tester.ensureVisible(section);
      await tester.pumpAndSettle();
      await tester.tap(section);
      await tester.pumpAndSettle();
      final title = find.text('Publication reporting');
      await tester.scrollUntilVisible(
        title,
        500,
        scrollable: find.byType(Scrollable).first,
        maxScrolls: 40,
      );
      await tester.pumpAndSettle();
      await tester.tap(title);
      await tester.pumpAndSettle();
      expect(choices, [false]);
      expect(find.textContaining('Verified at send: 0'), findsNothing);
      await tester.pumpWidget(const SizedBox.shrink());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );
}
