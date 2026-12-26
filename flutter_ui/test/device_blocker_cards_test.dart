import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/device_blocker_cards.dart';
import 'package:sanaa_agent_ui/screens/home/home_screen.dart';

void main() {
  testWidgets('artwork pause is visible until the owner clears it', (
    tester,
  ) async {
    Widget host(bool paused) => MaterialApp(
      home: Scaffold(
        body: SingleChildScrollView(
          child: DeviceBlockerCards(
            health: {'adPublishingPaused': paused},
            onRetry: () {},
          ),
        ),
      ),
    );
    await tester.pumpWidget(host(true));
    expect(find.text('My ad publishing is paused'), findsOneWidget);
    expect(find.textContaining('Pause ad publishing'), findsOneWidget);
    await tester.pumpWidget(host(false));
    expect(find.byKey(const ValueKey('artwork-review-blocker')), findsNothing);
  });

  testWidgets('YouTube warning clears only when reviewed or disabled', (
    tester,
  ) async {
    for (final state in ['UNKNOWN', 'DETECTED', 'OWNER_REVIEWED', 'DISABLED']) {
      await tester.pumpWidget(
        MaterialApp(
          home: Scaffold(
            body: SingleChildScrollView(
              child: DeviceBlockerCards(
                health: {'youtubePolicyState': state},
                onRetry: () {},
              ),
            ),
          ),
        ),
      );
      expect(
        find.byKey(const ValueKey('youtube-policy-blocker')),
        state == 'UNKNOWN' || state == 'DETECTED'
            ? findsOneWidget
            : findsNothing,
      );
    }
  });

  Widget hostGroq(Map<String, dynamic> status, {bool stale = false}) =>
      MaterialApp(
        home: Scaffold(
          body: SingleChildScrollView(
            child: DeviceBlockerCards(
              health: {'groqRateLimit': status},
              statusStale: stale,
              onRetry: () {},
            ),
          ),
        ),
      );

  testWidgets(
    'Groq warning appears only after the entire pool is rate-limited',
    (tester) async {
      for (final status in <Map<String, dynamic>>[
        {},
        {
          'allRateLimited': false,
          'configuredKeyCount': 3,
          'rateLimitedKeyCount': 2,
          'retryAfterMs': 8000,
        },
        {
          'allRateLimited': true,
          'configuredKeyCount': 0,
          'rateLimitedKeyCount': 0,
          'retryAfterMs': 8000,
        },
        {
          'allRateLimited': true,
          'configuredKeyCount': 3,
          'rateLimitedKeyCount': 2,
          'retryAfterMs': 8000,
        },
        {
          'allRateLimited': true,
          'configuredKeyCount': 3,
          'rateLimitedKeyCount': 3,
          'retryAfterMs': 0,
        },
      ]) {
        await tester.pumpWidget(hostGroq(status));
        expect(
          find.byKey(const ValueKey('groq-rate-limit-blocker')),
          findsNothing,
        );
      }
      await tester.pumpWidget(
        hostGroq({
          'allRateLimited': true,
          'configuredKeyCount': 3,
          'rateLimitedKeyCount': 3,
          'retryAfterMs': 8000,
        }, stale: true),
      );
      expect(find.text('All my Groq keys are rate-limited'), findsOneWidget);
      expect(find.textContaining('All 3 configured keys have'), findsOneWidget);
      expect(find.textContaining('about 8 seconds'), findsOneWidget);
      expect(
        find.text('Last known status. Refresh to check again.'),
        findsOneWidget,
      );
      await tester.pumpWidget(hostGroq({'allRateLimited': false}));
      expect(
        find.byKey(const ValueKey('groq-rate-limit-blocker')),
        findsNothing,
      );
    },
  );

  testWidgets('all blockers stay readable on a narrow screen with large text', (
    tester,
  ) async {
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
                  'groqRateLimit': {
                    'allRateLimited': true,
                    'configuredKeyCount': 2,
                    'rateLimitedKeyCount': 2,
                    'retryAfterMs': 120000,
                  },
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
    expect(find.textContaining('about 2 minutes'), findsOneWidget);
    await tester.tap(find.text('Check again').first);
    expect(checks, 1);
    expect(tester.takeException(), isNull);
  });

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
                'groqRateLimit': {
                  'allRateLimited': blocked,
                  'configuredKeyCount': 2,
                  'rateLimitedKeyCount': blocked ? 2 : 1,
                  'retryAfterMs': blocked ? 8000 : 0,
                },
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
        find.byKey(const ValueKey('groq-rate-limit-blocker')),
        findsOneWidget,
      );
      expect(
        tester.getTopLeft(find.byKey(const ValueKey('internet-blocker'))).dy,
        lessThan(250),
      );
      blocked = false;
      await tester.pump(const Duration(seconds: 16));
      await tester.pump();
      expect(find.byKey(const ValueKey('internet-blocker')), findsNothing);
      expect(find.byKey(const ValueKey('battery-blocker')), findsNothing);
      expect(
        find.byKey(const ValueKey('groq-rate-limit-blocker')),
        findsNothing,
      );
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
