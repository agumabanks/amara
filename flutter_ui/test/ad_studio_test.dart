import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/ad_studio_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final pixel = base64Decode(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWQAAAABJRU5ErkJggg==',
  );
  Map<String, dynamic> options(List<String> templates) => {
    'enabled': true,
    'templates': templates,
    'theme': 'automatic',
    for (final key in [
      'showPrice',
      'showPhone',
      'showLink',
      'showDescription',
      'showHook',
      'showLocation',
    ])
      key: true,
  };
  Map<String, dynamic> snapshot({
    List<Map<String, dynamic>> library = const [],
  }) => {
    'scope': '7:8',
    'business': 'Example Shop',
    'settings': {
      'revision': 0,
      'channels': {
        'groups': options(['square-calm', 'square-split']),
        'status': options(['editorial', 'poster']),
      },
    },
    'channels': [
      {
        'id': 'groups',
        'label': 'WhatsApp groups',
        'templates': ['square-calm', 'square-split'],
      },
      {
        'id': 'status',
        'label': 'WhatsApp Status',
        'templates': ['editorial', 'poster'],
      },
    ],
    'library': library,
  };
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );

  testWidgets(
    'paused publishing can be reviewed when the business is unavailable',
    (tester) async {
      var paused = true;
      final writes = <bool>[];
      var showcaseAttempts = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            switch (call.method) {
              case 'adPublishingPaused':
                return paused;
              case 'adStudio':
                throw PlatformException(
                  code: 'SHOP',
                  message: 'Open Soko Terminal',
                );
              case 'adStudioTemplates':
                return jsonEncode([
                  ...(snapshot()['channels'] as List),
                  {
                    'id': 'tiktok',
                    'label': 'TikTok',
                    'templates': ['showcase', 'poster', 'gallery'],
                  },
                ]);
              case 'adStudioSample':
                if ((call.arguments as Map)['template'] == 'showcase' &&
                    ++showcaseAttempts == 1) {
                  throw PlatformException(code: 'SAMPLE');
                }
                return pixel;
              case 'setAmaraSetting':
                expect((call.arguments as Map)['key'], 'adPublishingHold');
                paused = (call.arguments as Map)['value'] as bool;
                writes.add(paused);
                return true;
            }
            fail('Unexpected method ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
      await tester.pumpAndSettle();
      expect(
        find.text('Open Terminal to your shop, then try again.'),
        findsOneWidget,
      );
      expect(find.text('Template samples'), findsOneWidget);
      await tester.tap(find.text('TikTok'));
      await tester.pumpAndSettle();
      expect(find.text('Showcase'), findsOneWidget);
      await tester.tap(find.text('Retry image'));
      await tester.pumpAndSettle();
      expect(showcaseAttempts, 2);
      await tester.scrollUntilVisible(find.text('Gallery'), 250);
      expect(find.text('Gallery'), findsOneWidget);
      expect(find.text('Ad publishing paused'), findsOneWidget);
      await tester.tap(find.text('Resume ads'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(writes, isEmpty);
      await tester.tap(find.text('Resume ads'));
      await tester.pumpAndSettle();
      expect(paused, isTrue);
      await tester.tap(
        find.descendant(
          of: find.byType(AlertDialog),
          matching: find.text('Resume ads'),
        ),
      );
      await tester.pumpAndSettle();
      expect(paused, isFalse);
      expect(find.text('Ad publishing enabled'), findsOneWidget);
      await tester.tap(find.text('Pause ads'));
      await tester.pumpAndSettle();
      expect(find.text('Ad publishing paused'), findsOneWidget);
      expect(find.text('Resume ads'), findsOneWidget);
      expect(writes, [false, true]);
    },
  );

  testWidgets(
    'studio retries unknown publishing status and reconciles a failed write',
    (tester) async {
      var readable = false;
      var writes = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            switch (call.method) {
              case 'adPublishingPaused':
                if (!readable) throw PlatformException(code: 'UNAVAILABLE');
                return false;
              case 'setAmaraSetting':
                writes++;
                return false;
              case 'adStudio':
                return jsonEncode(snapshot());
              case 'adStudioTemplates':
                return jsonEncode(snapshot()['channels']);
              case 'adStudioSample':
                return pixel;
            }
            fail('Unexpected method ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Pause ads'), findsNothing);
      expect(find.text('Resume ads'), findsNothing);
      readable = true;
      await tester.tap(find.text('Retry status'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Pause ads'));
      await tester.pumpAndSettle();
      expect(writes, 1);
      expect(find.text('Ad publishing enabled'), findsOneWidget);
      expect(find.text('Pause ads'), findsOneWidget);
      expect(find.textContaining('Could not pause ads'), findsOneWidget);
    },
  );

  testWidgets('price choice saves only the selected business and channel', (
    tester,
  ) async {
    Map? saved;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'adPublishingPaused') return false;
          if (call.method == 'adStudio') return jsonEncode(snapshot());
          if (call.method == 'adStudioTemplates')
            return jsonEncode(snapshot()['channels']);
          if (call.method == 'adStudioSample') return pixel;
          if (call.method == 'saveAdStudio') {
            saved = call.arguments as Map;
            return jsonEncode({'revision': 1, 'channels': saved!['channels']});
          }
          fail('Unexpected publication or bridge method: ${call.method}');
        });
    await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Ad details'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(SwitchListTile, 'Price'));
    await tester.pumpAndSettle();
    expect(find.text('Unsaved'), findsOneWidget);
    await tester.tap(find.text('Save choices'));
    await tester.pumpAndSettle();
    expect(saved!['scope'], '7:8');
    expect(saved!['revision'], 0);
    expect(((saved!['channels'] as Map)['groups'] as Map)['showPrice'], false);
    expect(((saved!['channels'] as Map)['status'] as Map)['showPrice'], true);
    expect(find.text('Unsaved'), findsNothing);
  });
  testWidgets(
    'a rejected stale save keeps the owner choices visible and unsaved',
    (tester) async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'adPublishingPaused') return false;
            if (call.method == 'adStudio') return jsonEncode(snapshot());
            if (call.method == 'adStudioTemplates')
              return jsonEncode(snapshot()['channels']);
            if (call.method == 'adStudioSample') return pixel;
            if (call.method == 'saveAdStudio')
              throw PlatformException(
                code: 'STALE',
                message: 'Settings changed elsewhere; reload before saving',
              );
            fail('Unexpected method ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ad details'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(SwitchListTile, 'Price'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save choices'));
      await tester.pumpAndSettle();
      expect(
        find.text('Settings changed. Refresh before saving again.'),
        findsOneWidget,
      );
      expect(find.text('Unsaved'), findsOneWidget);
      expect(
        tester
            .widget<SwitchListTile>(
              find.widgetWithText(SwitchListTile, 'Price'),
            )
            .value,
        false,
      );
    },
  );
  testWidgets(
    'catalogue preview is explicit and never calls publication or enables a template',
    (tester) async {
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            if (call.method == 'adPublishingPaused') return false;
            if (call.method == 'adStudio') return jsonEncode(snapshot());
            if (call.method == 'adStudioTemplates')
              return jsonEncode(snapshot()['channels']);
            if (call.method == 'adStudioSample') return pixel;
            if (call.method == 'adStudioCatalogue')
              return jsonEncode([
                {'id': '17', 'title': 'Office chair', 'price': 'UGX 120,000'},
              ]);
            if (call.method == 'adStudioPreview')
              return {
                'frames': [pixel],
                'caption': 'Office chair\nExample Shop',
                'format': 'photo',
                'listing': 'Office chair',
                'seconds': [0],
              };
            fail('Preview must not save, enqueue or publish: ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
      await tester.pumpAndSettle();
      expect(calls, isNot(contains('adStudioCatalogue')));
      await tester.tap(
        find.descendant(
          of: find.byType(TabBar),
          matching: find.text('Preview'),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Load business offerings'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Generate preview'));
      await tester.pumpAndSettle();
      expect(calls, contains('adStudioPreview'));
      await tester.scrollUntilVisible(
        find.text('Caption'),
        250,
        scrollable: find
            .descendant(
              of: find.byKey(const ValueKey('studio-preview-scroll')),
              matching: find.byType(Scrollable),
            )
            .first,
      );
      await tester.tap(find.text('Caption'));
      await tester.pumpAndSettle();
      expect(find.text('Office chair\nExample Shop'), findsOneWidget);
      await tester.ensureVisible(find.text('Enlarge photo'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Enlarge photo'));
      await tester.pumpAndSettle();
      expect(find.byType(InteractiveViewer), findsOneWidget);
      await tester.tap(find.byType(CloseButton));
      await tester.pumpAndSettle();
      expect(find.byType(InteractiveViewer), findsNothing);
      expect(calls.where((c) => c == 'adStudioPreview').length, 1);
      expect(calls, isNot(contains('saveAdStudio')));
    },
  );
  testWidgets('an uncertain receipt stays unknown in the artwork library', (
    tester,
  ) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'adPublishingPaused') return false;
          if (call.method == 'adStudio')
            return jsonEncode(
              snapshot(
                library: [
                  {
                    'id': 'a',
                    'title': 'Office chair',
                    'template': 'square-calm',
                    'format': 'photo',
                    'caption': 'Example catalogue caption',
                    'delivery': 'UNCERTAIN',
                    'mediaAvailable': false,
                  },
                ],
              ),
            );
          if (call.method == 'adStudioTemplates')
            return jsonEncode(snapshot()['channels']);
          if (call.method == 'adStudioSample') return pixel;
          fail('Unexpected method ${call.method}');
        });
    await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Saved ads'));
    await tester.pumpAndSettle();
    expect(find.text('Delivery unknown · held'), findsOneWidget);
    expect(find.text('Publication verified'), findsNothing);
    expect(
      find.textContaining('Its delivery record is retained.'),
      findsOneWidget,
    );
  });
  testWidgets(
    'promotion editor saves confirmed terms without posting and uses Terminal delivery',
    (tester) async {
      Map? saved;
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            if (call.method == 'adPublishingPaused') return false;
            if (call.method == 'adStudio') return jsonEncode(snapshot());
            if (call.method == 'adStudioTemplates')
              return jsonEncode(snapshot()['channels']);
            if (call.method == 'adStudioSample') return pixel;
            if (call.method == 'adStudioCatalogue')
              return jsonEncode([
                {
                  'id': '17',
                  'title': 'Sample product',
                  'price': 'UGX 4,900',
                  'priceUgx': 4900,
                  'fixedPrice': true,
                },
              ]);
            if (call.method == 'saveAdStudio') {
              saved = call.arguments as Map;
              return jsonEncode({
                'revision': 1,
                'channels': saved!['channels'],
              });
            }
            fail('Unexpected publication or bridge call: ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: AdStudioScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Ad details'));
      await tester.pumpAndSettle();
      final details = find
          .descendant(
            of: find.byKey(const ValueKey('ad-studio-details')),
            matching: find.byType(Scrollable),
          )
          .first;
      await tester.ensureVisible(find.text('More ad details'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('More ad details'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.textContaining('Soko Terminal delivery settings'),
        250,
        scrollable: details,
      );
      expect(
        find.textContaining('Soko Terminal delivery settings'),
        findsOneWidget,
      );
      expect(
        find.widgetWithText(TextFormField, 'Delivery areas'),
        findsNothing,
      );
      await tester.scrollUntilVisible(
        find.text('Add discount promotion'),
        250,
        scrollable: details,
      );
      await tester.tap(find.text('Add discount promotion'));
      await tester.pumpAndSettle();
      expect(find.text('Current offer price: UGX 4,900'), findsOneWidget);
      await tester.enterText(find.byType(TextField).at(0), '8500');
      await tester.enterText(find.byType(TextField).at(1), '2026-11-03');
      await tester.enterText(find.byType(TextField).at(2), '2026-11-05');
      await tester.tap(find.text('Confirm terms'));
      await tester.pumpAndSettle();
      expect(find.text('Unsaved'), findsOneWidget);
      await tester.tap(find.text('Save choices'));
      await tester.pumpAndSettle();
      final group = (saved!['channels'] as Map)['groups'] as Map;
      expect((group['promotions'] as Map)['17'], {
        'listingId': '17',
        'originalPrice': 8500,
        'offerPrice': 4900,
        'startsOn': '2026-11-03',
        'endsOn': '2026-11-05',
      });
      expect(group.containsKey('deliveryAreas'), false);
      expect(calls.where((c) => c == 'saveAdStudio').length, 1);
    },
  );
}
