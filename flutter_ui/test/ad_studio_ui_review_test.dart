import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/ad_studio_screen.dart';

/// Real production widgets and bundled UI font; optional native raster inputs stay outside Git.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const bridge = MethodChannel('com.sanaa.agent/core');
  final boundaryKey = GlobalKey();
  final root = Platform.environment['SANAA_UI_REVIEW_ROOT'];
  final output = Platform.environment['SANAA_UI_REVIEW_OUTPUT'];
  final pixel = base64Decode(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWQAAAABJRU5ErkJggg==',
  );
  final fixture = root == null ? null : File('$root/template-catalogue.json');
  final definitions = fixture?.existsSync() == true
      ? jsonDecode(fixture!.readAsStringSync()) as List
      : [
          {
            'id': 'groups',
            'label': 'WhatsApp groups',
            'templates': [
              'square-calm',
              'sanaa-discovery',
              'sanaa-annotation',
              'sanaa-editorial',
            ],
            'templateDefinitions': [
              {
                'id': 'square-calm',
                'name': 'Calm',
                'description': 'A quiet product poster.',
                'collection': 'Original',
                'isNew': false,
              },
              for (final name in ['discovery', 'annotation', 'editorial'])
                {
                  'id': 'sanaa-$name',
                  'name': 'Sanaa ${name[0].toUpperCase()}${name.substring(1)}',
                  'description': 'A Sanaa product composition.',
                  'collection': 'Sanaa',
                  'isNew': true,
                },
            ],
          },
        ];
  setUpAll(() async {
    final font = FontLoader('Outfit');
    for (final name in ['Outfit.ttf', 'Outfit-600.ttf', 'Outfit-700.ttf']) {
      font.addFont(
        Future.value(
          ByteData.sublistView(
            File('test/fixtures/fonts/$name').readAsBytesSync(),
          ),
        ),
      );
    }
    await font.load();
    final icons = FontLoader('MaterialIcons')
      ..addFont(
        Future.value(
          ByteData.sublistView(
            File(
              'test/fixtures/fonts/MaterialIcons-Regular.otf',
            ).readAsBytesSync(),
          ),
        ),
      );
    await icons.load();
  });
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(bridge, null),
  );

  testWidgets(
    'review original and added templates with real type and an explicit comparison flow',
    (tester) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final briefPath = Platform.environment['SANAA_REVIEW_BRIEF'];
      final brief = briefPath == null
          ? null
          : jsonDecode(File(briefPath).readAsStringSync()) as Map;
      final merchant = brief?['merchant'] ?? 'Example Shop';
      final offering = brief?['product'] ?? 'Example product';
      final state = {
        'scope': '7:8',
        'business': merchant,
        'channels': definitions,
        'library': [],
        'settings': {
          'revision': 3,
          'channels': {
            for (final row in definitions)
              row['id']: {
                'enabled': true,
                'templates': (row['templates'] as List)
                    .where(
                      (id) =>
                          !id.toString().startsWith('sanaa-') &&
                          !id.toString().contains('offer-'),
                    )
                    .toList(),
                'theme': 'automatic',
                'mediaFormat': 'automatic',
                'promotions': <String, dynamic>{},
                for (final k in [
                  'showPrice',
                  'showPhone',
                  'showLink',
                  'showDescription',
                  'showHook',
                  'showLocation',
                  'showAvailability',
                  'showDelivery',
                ])
                  k: true,
              },
          },
        },
      };
      final calls = <String>[];
      Uint8List artwork(String id, String suffix, {String channel = 'groups'}) {
        if (root == null) return pixel;
        final number = suffix.startsWith('frame-')
            ? suffix.substring(6)
            : suffix == 'square'
            ? '0'
            : '2';
        final candidates = [
          File('$root/$channel/$id/frame-$number.jpg'),
          File('$root/$id-$suffix.jpg'),
        ];
        final file = candidates.where((f) => f.existsSync()).firstOrNull;
        if (file == null)
          fail('Missing native review artwork: $channel/$id/$suffix');
        return file.readAsBytesSync();
      }

      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(bridge, (call) async {
            calls.add(call.method);
            final args = call.arguments as Map? ?? {};
            switch (call.method) {
              case 'adPublishingPaused':
                return true;
              case 'adStudio':
                return jsonEncode(state);
              case 'adStudioTemplates':
                return jsonEncode(definitions);
              case 'adStudioSample':
                return artwork(
                  args['template'] as String,
                  args['channel'] == 'groups' ? 'square' : 'portrait',
                  channel: args['channel'] as String,
                );
              case 'adStudioCatalogue':
                return jsonEncode([
                  {
                    'id': '17',
                    'title': offering,
                    'price': brief?['price'] ?? '100,000/=',
                  },
                ]);
              case 'adStudioPreview':
                final id = args['template'] as String;
                final video = args['channel'] != 'groups';
                return {
                  'template': id,
                  'listing': offering,
                  'caption': '$offering\n$merchant',
                  'format': video ? 'video' : 'photo',
                  'frames': video
                      ? [
                          for (var i = 0; i < 3; i++)
                            artwork(
                              id,
                              'frame-$i',
                              channel: args['channel'] as String,
                            ),
                        ]
                      : [artwork(id, 'square')],
                  if (video)
                    'portraitArtwork': artwork(
                      id,
                      'portrait',
                      channel: args['channel'] as String,
                    ),
                  'seconds': video ? [0, 2.8, 6] : [0],
                  'sendAttempted': false,
                  'offerFingerprint': 'same-verified-review-offer',
                };
            }
            fail(
              'A visual review must not save, send or change the publishing pause: ${call.method}',
            );
          });
      await tester.pumpWidget(
        RepaintBoundary(
          key: boundaryKey,
          child: MaterialApp(
            debugShowCheckedModeBanner: false,
            theme: ThemeData(
              useMaterial3: true,
              brightness: Brightness.dark,
              platform: TargetPlatform.iOS,
              fontFamily: 'Outfit',
              scaffoldBackgroundColor: const Color(0xFF050606),
              colorScheme: const ColorScheme.dark(
                primary: Color(0xFF65E6C4),
                onPrimary: Color(0xFF002019),
                surface: Color(0xFF111313),
                onSurface: Color(0xFFF4F7F6),
              ),
              cardTheme: const CardThemeData(
                color: Color(0xFF1C1C1E),
                elevation: 0,
              ),
              inputDecorationTheme: InputDecorationTheme(
                filled: true,
                fillColor: const Color(0xFF2C2C2E),
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(16),
                  borderSide: BorderSide.none,
                ),
              ),
            ),
            home: const AdStudioScreen(),
          ),
        ),
      );
      await tester.pumpAndSettle();
      Future<void> capture(String name) async {
        expect(tester.takeException(), isNull);
        if (output == null) return;
        for (var attempt = 0; attempt < 5; attempt++) {
          await tester.runAsync(
            () => Future<void>.delayed(const Duration(milliseconds: 150)),
          );
          await tester.pumpAndSettle();
        }
        for (final element in find.byType(RawImage).evaluate()) {
          final render = element.findRenderObject();
          if (render is RenderBox && render.attached && render.hasSize) {
            final visible = (render.localToGlobal(Offset.zero) & render.size)
                .overlaps(Offset.zero & tester.view.physicalSize);
            if (visible)
              expect(
                (element.widget as RawImage).image,
                isNotNull,
                reason:
                    'Visible review artwork must finish decoding before capture',
              );
          }
        }

        await tester.runAsync(() async {
          final image =
              await (boundaryKey.currentContext!.findRenderObject()
                      as RenderRepaintBoundary)
                  .toImage(pixelRatio: 2);
          final bytes = await image.toByteData(format: ui.ImageByteFormat.png);
          final file = File('$output/$name.png');
          file.parent.createSync(recursive: true);
          file.writeAsBytesSync(bytes!.buffer.asUint8List());
          image.dispose();
        });
      }

      Future<void> visible(Finder target) async {
        if (target.evaluate().isEmpty)
          await tester.scrollUntilVisible(
            target,
            240,
            scrollable: find
                .descendant(
                  of: find.byKey(const ValueKey('template-gallery')),
                  matching: find.byType(Scrollable),
                )
                .first,
          );
        else
          await tester.ensureVisible(target);
        await tester.pumpAndSettle();
      }

      await capture('ui-originals-retained');
      await tester.tap(find.text('Ad details'));
      await tester.pumpAndSettle();
      await capture('ui-ad-details');
      await tester.tap(find.text('Templates').first);
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('studio-channel-groups')));
      await tester.pumpAndSettle();
      await capture('ui-channel-picker');
      await tester.tap(find.text('WhatsApp groups').last);
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('preview-my-product')));
      await tester.pumpAndSettle();
      await capture('ui-product-picker');
      await tester.tap(find.text('Templates').first);
      await tester.pumpAndSettle();

      tester.view.physicalSize = const Size(320, 740);
      await tester.pumpAndSettle();
      await capture('ui-small-phone');
      tester.platformDispatcher.textScaleFactorTestValue = 1.5;
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      await tester.pumpAndSettle();
      await capture('ui-large-text');
      tester.platformDispatcher.clearTextScaleFactorTestValue();
      tester.view.physicalSize = const Size(1100, 900);
      await tester.pumpAndSettle();
      await capture('ui-gallery-wide');
      tester.view.physicalSize = const Size(390, 844);
      await tester.pumpAndSettle();

      await visible(find.byKey(const ValueKey('collection-Sanaa')));
      await tester.tap(find.byKey(const ValueKey('collection-Sanaa')));
      await tester.pumpAndSettle();
      await capture('ui-sanaa-collection');
      for (final id in [
        'sanaa-discovery',
        'sanaa-annotation',
        'sanaa-editorial',
      ]) {
        final target = find.byKey(ValueKey('compare-$id'));
        await visible(target);
        await tester.tap(target);
        await tester.pumpAndSettle();
      }
      final use = find.byKey(const ValueKey('use-sanaa-annotation'));
      await visible(use);
      await tester.tap(use);
      await tester.pumpAndSettle();
      await capture('ui-template-choice');
      await tester.tap(find.byKey(const ValueKey('compare-selected')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Generate comparison'));
      await tester.pumpAndSettle();
      await tester.drag(
        find.text('Generate comparison'),
        const Offset(0, -450),
      );
      await tester.pumpAndSettle();
      await capture('ui-comparison-phone');
      tester.view.physicalSize = const Size(1100, 900);
      await tester.pumpAndSettle();
      await capture('ui-comparison-wide');
      expect(calls.where((m) => m == 'adStudioPreview').length, 3);
      expect(calls, isNot(contains('saveAdStudio')));
      tester.view.physicalSize = const Size(390, 844);
      await tester.pumpAndSettle();
      await tester.tap(
        find.descendant(
          of: find.byType(TabBar),
          matching: find.text('Templates'),
        ),
      );
      await tester.pumpAndSettle();
      final previewButton = find.byKey(
        const ValueKey('preview-sanaa-discovery'),
      );
      await visible(previewButton);
      await tester.tap(previewButton);
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('generate-preview')));
      await tester.pumpAndSettle();
      await capture('ui-generated-square');
      await tester.tap(find.byKey(const ValueKey('preview-product-picker')));
      await tester.pumpAndSettle();
      await capture('ui-searchable-products');
      await tester.tap(find.byType(CloseButton));
      await tester.pumpAndSettle();
      if (definitions.length > 1) {
        await tester.tap(find.byKey(const ValueKey('studio-channel-groups')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('TikTok').last);
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('generate-preview')));
        await tester.pumpAndSettle();
        await capture('ui-generated-portrait');
        tester.view.physicalSize = const Size(1100, 900);
        await tester.pumpAndSettle();
        await capture('ui-generated-portrait-wide');
      }
      expect(calls, isNot(contains('saveAdStudio')));
      expect(find.text('Ad publishing paused'), findsOneWidget);
    },
  );
}
