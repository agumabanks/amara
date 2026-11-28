import 'dart:io';
import 'dart:convert';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  const channel = MethodChannel('com.sanaa.agent/core');
  testWidgets('owner can turn Amara off from the redesigned power card', (
    tester,
  ) async {
    var ownerOn = true;
    final writes = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'amaraSettings') return {'amaraOn': ownerOn};
          if (call.method == 'setAmaraSetting') {
            writes.add(call);
            ownerOn = (call.arguments as Map)['value'] as bool;
          }
          return true;
        });
    addTearDown(
      () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null),
    );
    await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Amara is on'));
    final control = find.ancestor(
      of: find.text('Amara is on'),
      matching: find.byType(SwitchListTile),
    );
    await tester.tap(
      find.descendant(of: control, matching: find.byType(Switch)),
    );
    await tester.pumpAndSettle();
    expect(writes.single.arguments, {'key': 'amaraOn', 'value': false});
    expect(find.text('Amara is off'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });
  for (final scale in [1.0, 1.6]) {
    testWidgets(
      'Settings fits a narrow phone at text scale $scale without saving',
      (tester) async {
        tester.view.physicalSize = const Size(360, 800);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.resetPhysicalSize);
        addTearDown(tester.view.resetDevicePixelRatio);
        final writes = <MethodCall>[];
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, (call) async {
              if (call.method == 'amaraSettings')
                return {
                  'amaraOn': true,
                  'appVersion': '0.10.109',
                  'appBuild': 122,
                  'deviceModel': 'Amara device',
                  'tikTokEnabled': true,
                  'tikTokNotificationRepliesEnabled': true,
                  'tikTokSocialEnabled': true,
                  'whatsAppEnabled': true,
                  'whatsAppInboundEnabled': true,
                  'whatsAppReplyDelaySeconds': 30,
                };
              if (call.method == 'checkAppUpdate') return <String, dynamic>{};
              if (call.method == 'youtubeManagement') {
                return {
                  'youtubeQueue': 'No Shorts queued',
                  'youtubeManagement': {'channel': '', 'appInstalled': true},
                };
              }
              if (call.method == 'whatsAppReplyHealth') {
                return <String, dynamic>{
                  'available': true,
                  'observed': 0,
                  'latencySamples': 0,
                };
              }
              if (call.method == 'adPublishingPaused') return false;
              if (call.method == 'adStudioTemplates') return '[]';
              if (call.method == 'adStudioSample') {
                return base64Decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWQAAAABJRU5ErkJggg==');
              }
              if (call.method == 'adStudio') {
                throw PlatformException(code: 'SHOP_OFFLINE', message: 'Terminal is offline');
              }
              writes.add(call);
              return true;
            });
        addTearDown(
          () => TestDefaultBinaryMessengerBinding
              .instance
              .defaultBinaryMessenger
              .setMockMethodCallHandler(channel, null),
        );
        final fontDir = Platform.environment['AMARA_PREVIEW_FONT_DIR'];
        if (fontDir != null) {
          await tester.runAsync(() async {
            for (final entry in {
              'Roboto': 'Roboto-Regular.ttf',
              'MaterialIcons': 'MaterialIcons-Regular.otf',
            }.entries) {
              final loader = FontLoader(entry.key)
                ..addFont(
                  Future.value(
                    ByteData.sublistView(
                      File('$fontDir/${entry.value}').readAsBytesSync(),
                    ),
                  ),
                );
              await loader.load();
            }
          });
        }
        final key = GlobalKey();
        await tester.pumpWidget(
          MaterialApp(
            theme: ThemeData(
              fontFamily: 'Roboto',
              brightness: Brightness.dark,
              useMaterial3: true,
              scaffoldBackgroundColor: const Color(0xFF050606),
              colorScheme: const ColorScheme.dark(
                primary: Color(0xFF65E6C4),
                surface: Color(0xFF111313),
              ),
              cardTheme: CardThemeData(
                elevation: 0,
                margin: EdgeInsets.zero,
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(22),
                  side: const BorderSide(color: Color(0xFF242C29)),
                ),
              ),
            ),
            builder: (context, child) => MediaQuery(
              data: MediaQuery.of(
                context,
              ).copyWith(textScaler: TextScaler.linear(scale)),
              child: child!,
            ),
            home: RepaintBoundary(key: key, child: const SettingsScreen()),
          ),
        );
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        Future<void> capture(String name) async {
          if (Platform.environment['AMARA_SETTINGS_PREVIEW'] != '1') return;
          await tester.runAsync(() async {
            final boundary =
                key.currentContext!.findRenderObject()!
                    as RenderRepaintBoundary;
            final image = await boundary.toImage(pixelRatio: 2);
            final bytes = await image.toByteData(
              format: ui.ImageByteFormat.png,
            );
            File(
              '/tmp/amara122-settings-$name-${scale.toStringAsFixed(1)}.png',
            ).writeAsBytesSync(bytes!.buffer.asUint8List());
            image.dispose();
          });
        }

        await capture('overview');
        for (final panel in [
          'Soko Access',
          'Ad Studio 360',
          'TikTok',
          'Instagram',
          'YouTube Shorts',
          'WhatsApp Autopilot',
          'Memory & Recovery',
          'Market Intelligence',
          'General',
        ]) {
          await tester.scrollUntilVisible(find.text(panel), 180);
          await Scrollable.ensureVisible(tester.element(find.text(panel)), alignment: 0.25);
          await tester.pumpAndSettle();
          await tester.tap(find.text(panel));
          await tester.pumpAndSettle();
          expect(tester.takeException(), isNull, reason: panel);
          if (panel == 'Ad Studio 360') {
            expect(find.byTooltip('Refresh studio'), findsOneWidget);
            expect(find.text('Template samples'), findsOneWidget);
            expect(find.text('Save'), findsNothing);
            await tester.pageBack();
            await tester.pumpAndSettle();
            continue;
          }
          if (panel == 'WhatsApp Autopilot') await capture('whatsapp');
          await Scrollable.ensureVisible(tester.element(find.text(panel)), alignment: 0.25);
          await tester.pumpAndSettle();
          await tester.tap(find.text(panel));
          await tester.pumpAndSettle();
        }
        await tester.scrollUntilVisible(find.text('WhatsApp'), -300);
        await Scrollable.ensureVisible(tester.element(find.text('WhatsApp').first), alignment: 0.2);
        await tester.pumpAndSettle();
        await tester.tap(find.text('WhatsApp').first);
        await tester.pumpAndSettle();
        expect(find.text('Soko Access'), findsNothing);
        expect(find.text('Customer replies and contacts'), findsOneWidget);
        await Scrollable.ensureVisible(tester.element(find.text('WhatsApp Autopilot')), alignment: 0.1);
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        await capture('whatsapp-focused');
        expect(
          writes,
          isEmpty,
          reason:
              'Layout and refresh must never change permissions or settings',
        );
        await tester.pumpWidget(const SizedBox.shrink());
      },
    );
  }
}
