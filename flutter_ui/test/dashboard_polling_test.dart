import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/home/home_screen.dart';
import 'package:sanaa_agent_ui/screens/work/work_screen.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final screens = <String, Widget Function(bool)>{
    'Home': (active) => HomeScreen(active: active),
    'Work': (active) => WorkScreen(active: active),
    'Settings': (active) => SettingsScreen(active: active),
  };
  for (final entry in screens.entries) {
    testWidgets('${entry.key} only refreshes while visible and resumed', (
      tester,
    ) async {
      var reads = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            reads++;
            return <String, dynamic>{};
          });
      Widget host(bool active) => MaterialApp(
        home: MediaQuery(
          data: const MediaQueryData(disableAnimations: true),
          child: entry.value(active),
        ),
      );
      await tester.pumpWidget(host(false));
      await tester.pump(const Duration(seconds: 31));
      expect(reads, 0);
      await tester.pumpWidget(host(true));
      await tester.pump();
      expect(reads, greaterThan(0));
      final initial = reads;
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.hidden);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
      await tester.pump(const Duration(seconds: 31));
      expect(reads, initial);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.hidden);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pump();
      expect(reads, greaterThan(initial));
      final resumed = reads;
      await tester.pumpWidget(host(false));
      await tester.pump(const Duration(seconds: 31));
      expect(reads, resumed);
      await tester.pumpWidget(const SizedBox.shrink());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    });
  }
}
