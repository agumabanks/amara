import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/device_blocker_cards.dart';
import 'package:sanaa_agent_ui/screens/home/home_screen.dart';

void main() {
  testWidgets(
    'both blockers stay readable on a narrow screen with large text',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(320, 1400));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      var checks = 0;
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: MediaQuery(
              data: const MediaQueryData(textScaler: TextScaler.linear(1.5)),
              child: SingleChildScrollView(
                child: DeviceBlockerCards(
                  health: const {
                    'network': 'OFFLINE',
                    'batteryPaused': true,
                    'batteryPercent': 9,
                  },
                  onRetry: () {
                    checks++;
                  },
                ),
              ),
            ),
          ),
        ),
      );
      expect(find.text('I have no internet connection'), findsOneWidget);
      expect(find.text('My battery is low'), findsOneWidget);
      expect(find.text('9% battery'), findsOneWidget);
      await tester.tap(find.text('Check again').first);
      expect(checks, 1);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'unknown status is not offline and charging does not clear a battery hold',
    (tester) async {
      Widget host(Map<String, dynamic> health) => MaterialApp(
        home: Scaffold(
          body: SingleChildScrollView(
            child: DeviceBlockerCards(health: health, onRetry: () {}),
          ),
        ),
      );
      await tester.pumpWidget(host({}));
      expect(find.byType(Container), findsNothing);
      await tester.pumpWidget(
        host({
          'network': 'LIMITED',
          'batteryPaused': true,
          'batteryPercent': 15,
          'charging': true,
        }),
      );
      expect(find.text('My internet connection is limited'), findsOneWidget);
      expect(
        find.text(
          'Charging now. Work is paused and resumes automatically above 15%.',
        ),
        findsOneWidget,
      );
      await tester.pumpWidget(
        host({
          'network': 'ONLINE',
          'batteryPaused': false,
          'batteryPercent': 16,
        }),
      );
      expect(find.byKey(const ValueKey('internet-blocker')), findsNothing);
      expect(find.byKey(const ValueKey('battery-blocker')), findsNothing);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'Home shows live blockers above its overview and removes them after refresh',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      var blocked = true;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'operationalHealth')
              return {
                'network': blocked ? 'OFFLINE' : 'ONLINE',
                'batteryPaused': blocked,
                'batteryPercent': blocked ? 8 : 60,
              };
            return <String, dynamic>{};
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(
        const MaterialApp(
          home: MediaQuery(
            data: MediaQueryData(disableAnimations: true),
            child: HomeScreen(),
          ),
        ),
      );
      await tester.pump();
      await tester.pump();
      expect(find.byKey(const ValueKey('internet-blocker')), findsOneWidget);
      expect(
        tester.getTopLeft(find.byKey(const ValueKey('internet-blocker'))).dy,
        lessThan(250),
      );
      blocked = false;
      await tester.pump(const Duration(seconds: 16));
      await tester.pump();
      expect(find.byKey(const ValueKey('internet-blocker')), findsNothing);
      expect(find.byKey(const ValueKey('battery-blocker')), findsNothing);
      await tester.pumpWidget(const SizedBox.shrink());
      expect(tester.takeException(), isNull);
    },
  );
  testWidgets('device warnings do not wait for slow business dashboards', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    final pending = Completer<Map<String, dynamic>>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'autonomousDashboard') return pending.future;
          if (call.method == 'operationalHealth') return {'network': 'OFFLINE'};
          return <String, dynamic>{};
        });
    await tester.pumpWidget(
      const MaterialApp(
        home: MediaQuery(
          data: MediaQueryData(disableAnimations: true),
          child: HomeScreen(),
        ),
      ),
    );
    await tester.pump();
    await tester.pump();
    expect(find.text('I have no internet connection'), findsOneWidget);
    pending.complete({});
    await tester.pump();
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
