import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/work/jobs_analysis_screen.dart';

void main() {
  testWidgets(
    'a stalled schedule read leaves queue data visible and retryable',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      var requests = 0;
      final slow = Completer<Map<String, dynamic>>();
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'autonomousDashboard')
          return {
            'queue': {'dueCount': 7},
          };
        if (call.method == 'missionControl') {
          if (++requests == 1) return slow.future;
          return {
            'schedules': [
              {'name': 'Morning check', 'enabled': true},
            ],
          };
        }
        throw MissingPluginException();
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: JobsAnalysisScreen()));
      await tester.pumpAndSettle();
      expect(find.text('7'), findsOneWidget);
      await tester.tap(find.text('Jobs'));
      await tester.pumpAndSettle();
      expect(find.text('Checking schedules…'), findsOneWidget);
      await tester.pump(const Duration(seconds: 13));
      await tester.pump();
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.text('Morning check'), findsOneWidget);
      slow.complete({});
      await tester.pump();
      expect(find.text('Morning check'), findsOneWidget);
    },
  );
}
