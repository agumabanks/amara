import 'dart:async';
import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/receipts/receipts_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  TestWidgetsFlutterBinding.ensureInitialized();
  Map<String, dynamic> row(String key, String target) => {
    'idempotency_key': key,
    'target': target,
    'outcome': 'uncertain',
    'capability': 'post_youtube_short',
    'content_hash': 'technical-content-hash',
  };
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );

  testWidgets('receipts use plain language and load history only when opened', (
    tester,
  ) async {
    var histories = 0;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'actionReceipts') return [row('first', 'Soko 24')];
          if (call.method == 'receiptHistory') {
            histories++;
            return <dynamic>[];
          }
          return null;
        });
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.pumpAndSettle();
    expect(find.text('Please check'), findsOneWidget);
    expect(
      find.textContaining('Check the app before trying again'),
      findsOneWidget,
    );
    expect(find.textContaining('technical-content-hash'), findsNothing);
    expect(histories, 0);
    await tester.ensureVisible(find.text('More details'));
    await tester.tap(find.text('More details'));
    await tester.pumpAndSettle();
    expect(histories, 1);
    expect(find.textContaining('technical-content-hash'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('slow old receipt requests cannot replace the latest search', (
    tester,
  ) async {
    final initial = Completer<List<dynamic>>();
    final search = Completer<List<dynamic>>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'actionReceipts') {
            return (call.arguments as Map)['query'] == 'new'
                ? search.future
                : initial.future;
          }
          return <dynamic>[];
        });
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.enterText(find.byType(TextField), 'new');
    await tester.pump(const Duration(milliseconds: 301));
    search.complete([row('new', 'New result')]);
    await tester.pump();
    initial.complete([row('old', 'Old result')]);
    await tester.pump();
    expect(find.text('To: New result'), findsOneWidget);
    expect(find.text('To: Old result'), findsNothing);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('receipts fit a narrow screen with large text', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final preview = Platform.environment['AMARA_UI_PREVIEW'] == '1';
    if (preview) {
      await tester.runAsync(() async {
        for (final entry in {
          'Roboto': 'Roboto-Regular.ttf',
          'MaterialIcons': 'MaterialIcons-Regular.otf',
        }.entries) {
          final loader = FontLoader(entry.key)
            ..addFont(
              Future.value(
                ByteData.sublistView(
                  File(
                    '/opt/flutter/bin/cache/artifacts/material_fonts/${entry.value}',
                  ).readAsBytesSync(),
                ),
              ),
            );
          await loader.load();
        }
      });
    }
    final captureKey = GlobalKey();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          channel,
          (call) async => call.method == 'actionReceipts'
              ? [row('large', 'Soko 24')]
              : <dynamic>[],
        );
    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData(
          brightness: Brightness.dark,
          fontFamily: 'Roboto',
          colorScheme: const ColorScheme.dark(
            primary: Color(0xFF65E6C4),
            surface: Color(0xFF111313),
          ),
          scaffoldBackgroundColor: const Color(0xFF050606),
        ),
        builder: (context, child) => MediaQuery(
          data: MediaQuery.of(
            context,
          ).copyWith(textScaler: const TextScaler.linear(1.6)),
          child: child!,
        ),
        home: RepaintBoundary(key: captureKey, child: const ReceiptsScreen()),
      ),
    );
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    await tester.ensureVisible(find.text('More details'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    if (preview) {
      await tester.runAsync(() async {
        final boundary =
            captureKey.currentContext!.findRenderObject()!
                as RenderRepaintBoundary;
        final image = await boundary.toImage(pixelRatio: 2);
        final bytes = await image.toByteData(format: ui.ImageByteFormat.png);
        File(
          '/tmp/amara-receipts-large.png',
        ).writeAsBytesSync(bytes!.buffer.asUint8List());
        image.dispose();
      });
    }
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
