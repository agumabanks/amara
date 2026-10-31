import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/bridge/agent_channel.dart';
import 'package:sanaa_agent_ui/screens/dashboard/dashboard_screen.dart';
import 'package:sanaa_agent_ui/screens/onboarding/onboarding_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  late Map<String, bool> permissions;
  late List<String> calls;
  Future<dynamic> Function(MethodCall)? override;

  setUp(() {
    permissions = {
      'accessibility': true,
      'battery': false,
      'overlay': false,
      'notificationAccess': false,
      'notifications': false,
    };
    calls = [];
    override = null;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls.add(call.method);
          if (override != null) {
            final result = await override!(call);
            if (result != null) return result;
          }
          switch (call.method) {
            case 'permissionStatus':
              return permissions;
            case 'startAgent':
            case 'syncConfig':
              return true;
            case 'agentStatus':
            case 'capabilityHealth':
            case 'revenueDashboard':
              return <String, dynamic>{};
            default:
              return null;
          }
        });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  test(
    'setup requires Accessibility for every combination of optional grants',
    () {
      for (var mask = 0; mask < 16; mask++) {
        for (final accessibility in [false, true]) {
          final state = PermissionState(
            accessibility: accessibility,
            battery: mask & 1 != 0,
            overlay: mask & 2 != 0,
            notificationAccess: mask & 4 != 0,
            notifications: mask & 8 != 0,
          );
          expect(state.ready, accessibility);
        }
      }
    },
  );

  Future<void> showStart(WidgetTester tester) async {
    await tester.pumpWidget(const MaterialApp(home: OnboardingScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.byType(FilledButton),
      350,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
  }

  testWidgets('starts and reaches dashboard with every optional grant absent', (
    tester,
  ) async {
    await showStart(tester);
    expect(
      tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
      isNotNull,
    );
    await tester.tap(find.text('Start Amara'));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    expect(calls.where((method) => method == 'startAgent'), hasLength(1));
    expect(find.byType(DashboardScreen), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('blocks start when Accessibility is missing', (tester) async {
    permissions.updateAll((key, value) => key != 'accessibility');
    await showStart(tester);
    expect(find.text('Enable Accessibility to continue'), findsOneWidget);
    expect(
      tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
      isNull,
    );
    expect(calls, isNot(contains('startAgent')));
  });

  testWidgets('a pending backend sync never delays local permissions', (
    tester,
  ) async {
    final sync = Completer<bool>();
    override = (call) async => call.method == 'syncConfig' ? sync.future : null;
    await showStart(tester);
    expect(find.text('Start Amara'), findsOneWidget);
    expect(
      tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
      isNotNull,
    );
    sync.complete(true);
    await tester.pump();
  });

  testWidgets('unsupported optional settings leave setup usable', (
    tester,
  ) async {
    override = (call) async {
      if (call.method == 'openOverlay') {
        throw PlatformException(code: 'UNAVAILABLE');
      }
      return null;
    };
    await tester.pumpWidget(const MaterialApp(home: OnboardingScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Display over apps'), 180);
    final card = find
        .ancestor(
          of: find.text('Display over apps'),
          matching: find.byType(Container),
        )
        .first;
    await tester.ensureVisible(
      find.descendant(of: card, matching: find.byType(IconButton)),
    );
    await tester.tap(
      find.descendant(of: card, matching: find.byType(IconButton)),
    );
    await tester.pump();
    expect(tester.takeException(), isNull);
    expect(
      find.textContaining('Optional permissions can be skipped'),
      findsOneWidget,
    );
    await tester.scrollUntilVisible(find.byType(FilledButton), 250);
    expect(
      tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
      isNotNull,
    );
  });

  testWidgets('rechecks Accessibility before completing setup', (tester) async {
    await showStart(tester);
    permissions['accessibility'] = false;
    await tester.tap(find.text('Start Amara'));
    await tester.pumpAndSettle();
    expect(calls, isNot(contains('startAgent')));
    expect(find.text('Enable Accessibility to continue'), findsOneWidget);
  });

  testWidgets(
    'permission check failure offers retry without granting readiness',
    (tester) async {
      override = (call) async {
        if (call.method == 'permissionStatus') {
          throw PlatformException(code: 'UNAVAILABLE');
        }
        return null;
      };
      await showStart(tester);
      expect(
        find.textContaining('Could not check permissions'),
        findsOneWidget,
      );
      expect(
        tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,
        isNull,
      );
      override = null;
      await tester.tap(find.text('Check again'));
      await tester.pumpAndSettle();
      expect(find.text('Start Amara'), findsOneWidget);
    },
  );
}
