import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';
import 'package:sanaa_agent_ui/screens/work/work_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  final writes = <MethodCall>[];
  setUp(() {
    writes.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings')
            return {
              'amaraOn': true,
              'appVersion': '0.10.413',
              'appBuild': 431,
              'whatsAppEnabled': true,
            };
          if (call.method == 'autonomousDashboard')
            return {
              'loop': {
                'running': true,
                'ownerOn': true,
                'state': 'SLEEPING',
                'lastSummary': 'Waiting for eligible work',
              },
              'queue': {
                'dueCount': 1,
                'scheduledCount': 1,
                'items': [
                  {
                    'key': 'wa',
                    'kind': 'WA_BROADCAST',
                    'domain': 'WHATSAPP',
                    'due': true,
                    'attempt': 0,
                    'risk': 'MEDIUM',
                  },
                  {
                    'key': 'tt',
                    'kind': 'TIKTOK_POST_PUBLISH',
                    'domain': 'TIKTOK',
                    'due': false,
                    'attempt': 0,
                    'risk': 'MEDIUM',
                  },
                ],
                'needsReview': [
                  {
                    'key': 'unknown',
                    'kind': 'WA_BROADCAST',
                    'conversation': 'Example group',
                    'reason': 'Delivery remains unknown',
                  },
                ],
              },
            };
          if (call.method == 'missionControl' ||
              call.method == 'checkAppUpdate' ||
              call.method == 'youtubeManagement')
            return <String, dynamic>{};
          if (call.method == 'setAmaraSetting' ||
              call.method == 'closeWorkReview' ||
              call.method == 'archivePendingWork')
            writes.add(call);
          return null;
        });
  });
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );

  Future<void> capture(WidgetTester tester, GlobalKey key, String name) async {
    if (Platform.environment['AMARA_NAV_PREVIEW'] != '1') return;
    await tester.runAsync(() async {
      final render =
          key.currentContext!.findRenderObject()! as RenderRepaintBoundary;
      final image = await render.toImage(pixelRatio: 2);
      final bytes = await image.toByteData(format: ui.ImageByteFormat.png);
      File(
        '/tmp/amara431-$name.png',
      ).writeAsBytesSync(bytes!.buffer.asUint8List());
      image.dispose();
    });
  }

  Future<void> show(
    WidgetTester tester,
    GlobalKey key,
    Widget screen,
    double scale,
  ) async {
    tester.view.physicalSize = const Size(390, 844);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    if (Platform.environment['AMARA_NAV_PREVIEW'] == '1') {
      await tester.runAsync(() async {
        for (final entry in {
          'Roboto': 'Roboto-Regular.ttf',
          'MaterialIcons': 'MaterialIcons-Regular.otf',
        }.entries) {
          final file = File(
            '/opt/flutter/bin/cache/artifacts/material_fonts/${entry.value}',
          );
          if (file.existsSync())
            await (FontLoader(entry.key)..addFont(
                  Future.value(ByteData.sublistView(file.readAsBytesSync())),
                ))
                .load();
        }
      });
    }
    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData(
          brightness: Brightness.dark,
          fontFamily: 'Roboto',
          useMaterial3: true,
          colorScheme: const ColorScheme.dark(primary: Color(0xFF65E6C4)),
        ),
        builder: (context, child) => MediaQuery(
          data: MediaQuery.of(
            context,
          ).copyWith(textScaler: TextScaler.linear(scale)),
          child: child!,
        ),
        home: RepaintBoundary(key: key, child: screen),
      ),
    );
    await tester.pumpAndSettle();
  }

  for (final scale in [1.0, 1.6]) {
    testWidgets(
      'Settings search and back navigation never change owner settings at $scale',
      (tester) async {
        final key = GlobalKey();
        await show(tester, key, const SettingsScreen(), scale);
        await capture(tester, key, 'settings-$scale');
        await tester.enterText(find.byType(TextField), 'quiet hours');
        await tester.pumpAndSettle();
        expect(find.text('Posting plan'), findsOneWidget);
        expect(find.text('Soko Access'), findsNothing);
        await tester.tap(find.text('Posting plan'));
        await tester.pumpAndSettle();
        expect(find.text('TikTok · posts per day'), findsOneWidget);
        await tester.tap(find.byTooltip('Back to settings'));
        await tester.pumpAndSettle();
        expect(
          tester.widget<TextField>(find.byType(TextField)).controller!.text,
          'quiet hours',
        );
        await tester.enterText(find.byType(TextField), 'unmatched setting');
        await tester.pumpAndSettle();
        expect(find.textContaining('No results'), findsOneWidget);
        await tester.enterText(find.byType(TextField), 'recovery');
        await tester.pumpAndSettle();
        await tester.tap(find.text('Memory & Recovery'));
        await tester.pumpAndSettle();
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(
          tester.widget<TextField>(find.byType(TextField)).controller!.text,
          'recovery',
        );
        expect(writes, isEmpty);
        expect(tester.takeException(), isNull);
        await tester.pumpWidget(const SizedBox.shrink());
      },
    );

    testWidgets(
      'Work filters retain guarded review and useful tools at $scale',
      (tester) async {
        final key = GlobalKey();
        await show(tester, key, const WorkScreen(), scale);
        await capture(tester, key, 'work-$scale');
        await tester.ensureVisible(find.byType(TextField));
        await tester.pumpAndSettle();
        await tester.enterText(find.byType(TextField), 'whatsapp');
        await tester.pumpAndSettle();
        expect(
          find.textContaining('TikTok', findRichText: true).hitTestable(),
          findsNothing,
        );
        await tester.ensureVisible(find.textContaining('Attention').first);
        await tester.pumpAndSettle();
        await tester.tap(find.textContaining('Attention').first);
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Needs review (1)'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Needs review (1)'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Example group'));
        await tester.pumpAndSettle();
        expect(find.text('Example group'), findsOneWidget);
        expect(writes, isEmpty);
        await tester.ensureVisible(find.text('Tools'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Tools'));
        await tester.pumpAndSettle();
        expect(find.text('Publication receipts'), findsOneWidget);
        expect(find.text('Meetings and reminders'), findsOneWidget);
        expect(tester.takeException(), isNull);
        await tester.pumpWidget(const SizedBox.shrink());
      },
    );
  }
}
