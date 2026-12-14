import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/ad_studio_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUpAll(() async {
    final font = FontLoader('Outfit')
      ..addFont(
        Future.value(
          ByteData.sublistView(
            File('test/fixtures/fonts/Outfit.ttf').readAsBytesSync(),
          ),
        ),
      );
    await font.load();
  });
  const bridge = MethodChannel('com.sanaa.agent/core');
  final pixel = base64Decode(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWQAAAABJRU5ErkJggg==',
  );
  final definitions = [
    {
      'id': 'square-calm',
      'name': 'Calm',
      'description': 'A quiet product poster.',
      'collection': 'Original',
      'isNew': false,
    },
    {
      'id': 'square-framed',
      'name': 'Framed',
      'description': 'A frame around the product.',
      'collection': 'Original',
      'isNew': false,
    },
    {
      'id': 'sanaa-discovery',
      'name': 'Sanaa Discovery',
      'description': 'A photographic reveal.',
      'collection': 'Sanaa',
      'isNew': true,
    },
    {
      'id': 'sanaa-annotation',
      'name': 'Sanaa Annotation',
      'description': 'A purposeful drawn mark.',
      'collection': 'Sanaa',
      'isNew': true,
    },
    {
      'id': 'sanaa-editorial',
      'name': 'Sanaa Editorial',
      'description': 'A quiet editorial portrait.',
      'collection': 'Sanaa',
      'isNew': true,
    },
    {
      'id': 'future-template',
      'name': 'Merchant Story',
      'description': 'A future registered design.',
      'collection': 'Merchant',
      'isNew': true,
    },
    for (final entry in {
      'pure-space': 'Pure Space',
      'signature-halo': 'Signature Halo',
      'diagonal-deal': 'Diagonal Deal',
    }.entries)
      {
        'id': entry.key,
        'name': entry.value,
        'description': 'Original product composition.',
        'collection': 'Original studio',
        'isNew': true,
      },
  ];
  late Map<String, dynamic> state;
  late List<MethodCall> calls;
  var video = false, changeOffer = false;
  var times = <num>[0, 2.8, 6];
  setUp(() {
    video = false;
    times = <num>[0, 2.8, 6];
    changeOffer = false;
    state = {
      'scope': '7:8',
      'business': 'Example Shop',
      'channels': [
        {
          'id': 'groups',
          'label': 'WhatsApp groups',
          'templates': definitions.map((d) => d['id']).toList(),
          'templateDefinitions': definitions,
        },
      ],
      'settings': {
        'revision': 3,
        'channels': {
          'groups': {
            'enabled': true,
            'templates': ['square-calm', 'square-framed'],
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
      'library': [],
    };
    calls = [];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(bridge, (call) async {
          calls.add(call);
          switch (call.method) {
            case 'adPublishingPaused':
              return true;
            case 'adStudio':
              return jsonEncode(state);
            case 'adStudioTemplates':
              return jsonEncode(state['channels']);
            case 'adStudioSample':
              return pixel;
            case 'adStudioCatalogue':
              return jsonEncode([
                {'id': '17', 'title': 'Office chair', 'price': '100,000/='},
                {'id': '18', 'title': 'Desk lamp', 'price': '50,000/='},
              ]);
            case 'adStudioPreview':
              return {
                'template': (call.arguments as Map)['template'],
                'frames': video ? List.filled(times.length, pixel) : [pixel],
                'caption': 'Office chair\nExample Shop',
                'format': video ? 'video' : 'photo',
                'listing': 'Office chair',
                'seconds': video ? times : [0],
                'sendAttempted': false,
                'offerFingerprint': changeOffer
                    ? '${calls.where((c) => c.method == 'adStudioPreview').length}'
                    : 'verified-offer',
              };
            case 'adStudioPlayPreview':
              return true;
            case 'saveAdStudio':
              final args = call.arguments as Map;
              state['settings'] = {'revision': 4, 'channels': args['channels']};
              return jsonEncode(state['settings']);
          }
          fail(
            'Studio must not publish, install or alter owner controls: ${call.method}',
          );
        });
  });
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(bridge, null),
  );

  Future<void> open(WidgetTester tester) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData(fontFamily: 'Outfit'),
        home: const AdStudioScreen(),
      ),
    );
    await tester.pumpAndSettle();
  }

  Future<void> visible(WidgetTester tester, Finder target) async {
    if (target.evaluate().isEmpty) {
      await tester.scrollUntilVisible(
        target,
        220,
        scrollable: find
            .descendant(
              of: find.byKey(const ValueKey('template-gallery')),
              matching: find.byType(Scrollable),
            )
            .first,
      );
    } else {
      await tester.ensureVisible(target);
    }
    await tester.pumpAndSettle();
  }

  testWidgets(
    'the first phone screen exposes a complete design and a product preview action',
    (tester) async {
      tester.view.padding = const FakeViewPadding(top: 24, bottom: 24);
      tester.view.viewPadding = const FakeViewPadding(top: 24, bottom: 24);
      addTearDown(tester.view.resetPadding);
      addTearDown(tester.view.resetViewPadding);
      tester.view.devicePixelRatio = 1;
      for (final viewport in [const Size(320, 711), const Size(390, 844)]) {
        tester.view.physicalSize = viewport;
        await tester.pumpWidget(const SizedBox.shrink());
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.resetPhysicalSize);
        addTearDown(tester.view.resetDevicePixelRatio);
        await open(tester);
        expect(find.text('Choose a look').hitTestable(), findsOneWidget);
        expect(
          find.byKey(const ValueKey('collection-Sanaa')).hitTestable(),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('use-square-calm')).hitTestable(),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('preview-square-calm')).hitTestable(),
          findsOneWidget,
        );
        expect(find.text('Saved ads').hitTestable(), findsOneWidget);
        await tester.tap(find.byKey(const ValueKey('preview-my-product')));
        await tester.pumpAndSettle();
        expect(find.text('Office chair'), findsOneWidget);
        expect(find.text('Generate preview').hitTestable(), findsOneWidget);
        expect(calls.where((c) => c.method == 'adStudioPreview'), isEmpty);
        expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
      }
    },
  );

  testWidgets(
    'changing product removes the previous comparison before generating another',
    (tester) async {
      await open(tester);
      for (final id in ['square-calm', 'sanaa-discovery']) {
        await visible(tester, find.byKey(ValueKey('compare-$id')));
        await tester.tap(find.byKey(ValueKey('compare-$id')));
        await tester.pumpAndSettle();
      }
      await tester.tap(find.byKey(const ValueKey('compare-selected')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Generate comparison'));
      await tester.pumpAndSettle();
      expect(find.text('Compare the artwork'), findsOneWidget);
      await tester.drag(find.text('Generate comparison'), const Offset(0, 800));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Office chair').first);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Desk lamp').last);
      await tester.pumpAndSettle();
      expect(find.text('Compare the artwork'), findsNothing);
      expect(calls.where((c) => c.method == 'adStudioPreview').length, 2);
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
    },
  );

  testWidgets(
    'channel selection resets collection filters and preserves both channels choices',
    (tester) async {
      state = Map<String, dynamic>.from(jsonDecode(jsonEncode(state)) as Map);
      final other = Map<String, dynamic>.from(
        (state['channels'] as List).first as Map,
      );
      other['id'] = 'status';
      other['label'] = 'WhatsApp Status';
      other['templates'] = ['square-calm'];
      other['templateDefinitions'] = [definitions.first];
      state['channels'] = [...state['channels'] as List, other];
      ((state['settings'] as Map)['channels'] as Map)['status'] = {
        ...((state['settings'] as Map)['channels'] as Map)['groups'] as Map,
        'templates': ['square-calm'],
      };
      await open(tester);
      await visible(tester, find.byKey(const ValueKey('collection-Sanaa')));
      await tester.tap(find.byKey(const ValueKey('collection-Sanaa')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('studio-channel-groups')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('WhatsApp Status').last);
      await tester.pumpAndSettle();
      expect(find.text('Calm'), findsOneWidget);
      expect(
        find.text('No matching templates. Try another collection or search.'),
        findsNothing,
      );
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
      expect(
        ((state['settings'] as Map)['channels'] as Map)['groups']['templates'],
        ['square-calm', 'square-framed'],
      );
    },
  );

  testWidgets(
    'new and future registered templates appear without replacing saved choices',
    (tester) async {
      await open(tester);
      expect(find.text('2 selected · Square samples'), findsOneWidget);
      await visible(tester, find.byKey(const ValueKey('collection-Sanaa')));
      await tester.tap(find.byKey(const ValueKey('collection-Sanaa')));
      await tester.pumpAndSettle();
      await visible(tester, find.text('Sanaa Discovery'));
      expect(find.text('Sanaa Discovery'), findsOneWidget);
      expect(find.text('Calm'), findsNothing);
      expect(
        tester
            .widget<CheckboxListTile>(
              find.byKey(const ValueKey('use-sanaa-discovery')),
            )
            .value,
        isFalse,
      );
      await visible(tester, find.byKey(const ValueKey('use-sanaa-discovery')));
      await tester.tap(find.byKey(const ValueKey('use-sanaa-discovery')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save choices'));
      await tester.pumpAndSettle();
      final saved =
          (calls.singleWhere((c) => c.method == 'saveAdStudio').arguments
              as Map);
      expect(saved['scope'], '7:8');
      expect(saved['revision'], 3);
      expect(((saved['channels'] as Map)['groups'] as Map)['templates'], [
        'square-calm',
        'square-framed',
        'sanaa-discovery',
      ]);
      await tester.pumpWidget(const SizedBox());
      await open(tester);
      expect(find.text('3 selected · Square samples'), findsOneWidget);
      await visible(tester, find.byKey(const ValueKey('collection-Merchant')));
      await tester.tap(find.byKey(const ValueKey('collection-Merchant')));
      await tester.pumpAndSettle();
      await visible(tester, find.text('Merchant Story'));
      expect(find.text('Merchant Story'), findsOneWidget);
    },
  );

  testWidgets('original studio templates are discoverable and selectable', (
    tester,
  ) async {
    await open(tester);
    await visible(
      tester,
      find.byKey(const ValueKey('collection-Original studio')),
    );
    await tester.tap(find.byKey(const ValueKey('collection-Original studio')));
    await tester.pumpAndSettle();
    for (final id in ['pure-space', 'signature-halo', 'diagonal-deal']) {
      final target = find.byKey(ValueKey('use-$id'));
      await visible(tester, target);
      await tester.tap(target);
      await tester.pumpAndSettle();
    }
    await tester.tap(find.text('Save choices'));
    await tester.pumpAndSettle();
    final saved =
        calls.singleWhere((c) => c.method == 'saveAdStudio').arguments as Map;
    expect(
      ((saved['channels'] as Map)['groups'] as Map)['templates'],
      containsAll([
        'square-calm',
        'square-framed',
        'pure-space',
        'signature-halo',
        'diagonal-deal',
      ]),
    );
  });

  testWidgets(
    'comparison uses the same offering and never saves unsaved options or enables designs',
    (tester) async {
      await open(tester);
      await tester.tap(find.text('Ad details'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(SwitchListTile, 'Price'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Templates').first);
      await tester.pumpAndSettle();
      for (final id in ['square-calm', 'sanaa-discovery']) {
        final target = find.byKey(ValueKey('compare-$id'));
        await visible(tester, target);
        await tester.tap(target);
        await tester.pumpAndSettle();
      }
      final compare = find.byKey(const ValueKey('compare-selected'));
      await tester.tap(compare);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Generate comparison'));
      await tester.pumpAndSettle();
      final previews = calls
          .where((c) => c.method == 'adStudioPreview')
          .map((c) => c.arguments as Map)
          .toList();
      expect(previews.length, 2);
      expect(previews.map((a) => a['template']), [
        'square-calm',
        'sanaa-discovery',
      ]);
      for (final a in previews) {
        expect(a['scope'], '7:8');
        expect(a['listingId'], '17');
        expect(a['channel'], 'groups');
        expect(a['revision'], 3);
        expect((a['options'] as Map)['showPrice'], false);
      }
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
      expect(
        ((state['settings'] as Map)['channels'] as Map)['groups']['templates'],
        ['square-calm', 'square-framed'],
      );
      await tester.drag(
        find.text('Generate comparison'),
        const Offset(0, -350),
      );
      await tester.pumpAndSettle();
      expect(find.text('Compare the artwork'), findsOneWidget);
    },
  );

  testWidgets(
    'search and collection filters leave template choices untouched',
    (tester) async {
      await open(tester);
      await tester.tap(find.byKey(const ValueKey('template-search')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, 'annotation');
      await tester.pumpAndSettle();
      await visible(tester, find.text('Sanaa Annotation'));
      expect(find.text('Sanaa Annotation'), findsOneWidget);
      expect(find.text('Sanaa Discovery'), findsNothing);
      await tester.drag(
        find.byKey(const ValueKey('template-gallery')),
        const Offset(0, 2000),
      );
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, 'missing');
      await tester.pumpAndSettle();
      expect(find.textContaining('No matching templates.'), findsOneWidget);
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
      expect(find.text('Ad publishing paused'), findsOneWidget);
    },
  );

  testWidgets(
    'small phone and large text have no overflowing template controls',
    (tester) async {
      tester.view.physicalSize = const Size(320, 740);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      for (final scale in [1.5, 2.0]) {
        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pumpWidget(
          MaterialApp(
            builder: (context, child) => MediaQuery(
              data: MediaQuery.of(
                context,
              ).copyWith(textScaler: TextScaler.linear(scale)),
              child: child!,
            ),
            home: const AdStudioScreen(),
          ),
        );
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        await visible(tester, find.byKey(const ValueKey('collection-Sanaa')));
        await tester.tap(find.byKey(const ValueKey('collection-Sanaa')));
        await tester.pumpAndSettle();
        await visible(
          tester,
          find.byKey(const ValueKey('use-sanaa-discovery')),
        );
        await tester.tap(find.byKey(const ValueKey('use-sanaa-discovery')));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        expect(find.text('Save choices'), findsOneWidget);
      }
    },
  );
  testWidgets(
    'a changed offer stops the comparison without saving or showing mixed results',
    (tester) async {
      changeOffer = true;
      await open(tester);
      for (final id in ['square-calm', 'sanaa-discovery']) {
        final target = find.byKey(ValueKey('compare-$id'));
        await visible(tester, target);
        await tester.tap(target);
        await tester.pumpAndSettle();
      }
      await tester.tap(find.byKey(const ValueKey('compare-selected')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Generate comparison'));
      await tester.pumpAndSettle();
      expect(
        find.text(
          'This offering changed. Generate a fresh preview to compare the same offer.',
        ),
        findsOneWidget,
      );
      expect(find.text('Compare the artwork'), findsNothing);
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
    },
  );

  testWidgets('product motion previews label all six beats', (tester) async {
    state['channels'][0]['id'] = 'tiktok';
    state['channels'][0]['label'] = 'TikTok';
    state['settings']['channels']['tiktok'] = state['settings']['channels']
        .remove('groups');
    video = true;
    times = [1, 3.5, 6.5, 9.5, 12, 14.8];
    await open(tester);
    await tester.tap(
      find.descendant(of: find.byType(TabBar), matching: find.text('Preview')),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Load business offerings'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Generate preview'));
    await tester.pumpAndSettle();
    for (final beat in [
      'Reveal · 1.0s',
      'Product · 3.5s',
      'Detail · 6.5s',
      'View · 9.5s',
      'Price · 12.0s',
      'Order · 14.8s',
    ]) {
      expect(find.text(beat), findsOneWidget);
    }
    expect(calls.where((c) => c.method == 'adStudioPlayPreview'), isEmpty);
  });

  testWidgets('playable video is explicit and bound to the reviewed offering', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(390, 844);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    state['channels'][0]['id'] = 'tiktok';
    state['channels'][0]['label'] = 'TikTok';
    state['settings']['channels']['tiktok'] = state['settings']['channels']
        .remove('groups');
    video = true;
    await open(tester);
    await tester.tap(
      find.descendant(of: find.byType(TabBar), matching: find.text('Preview')),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Load business offerings'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Generate preview'));
    await tester.pumpAndSettle();
    final canvas = tester.getRect(
      find.byKey(const ValueKey('studio-preview-canvas')),
    );
    expect(
      canvas.bottom,
      lessThan(
        tester.getTopLeft(find.byKey(const ValueKey('generate-preview'))).dy,
      ),
    );
    expect(calls.where((c) => c.method == 'adStudioPlayPreview'), isEmpty);
    await tester.scrollUntilVisible(
      find.text('Play video preview'),
      250,
      scrollable: find
          .descendant(
            of: find.byKey(const ValueKey('studio-preview-scroll')),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Play video preview'));
    await tester.pumpAndSettle();
    final play =
        calls.singleWhere((c) => c.method == 'adStudioPlayPreview').arguments
            as Map;
    expect(play['scope'], '7:8');
    expect(play['listingId'], '17');
    expect(play['offerFingerprint'], 'verified-offer');
    expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
    expect(find.text('Ad publishing paused'), findsOneWidget);
  });
  testWidgets(
    'a product search changes only the preview and keeps the complete square canvas visible',
    (tester) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      await open(tester);
      await tester.tap(find.byKey(const ValueKey('preview-my-product')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('preview-product-picker')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('studio-picker-search')),
        'desk',
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('studio-pick-17')), findsNothing);
      await tester.tap(find.byKey(const ValueKey('studio-pick-18')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('generate-preview')));
      await tester.pumpAndSettle();
      final preview =
          calls.singleWhere((c) => c.method == 'adStudioPreview').arguments
              as Map;
      expect(preview['listingId'], '18');
      final canvas = tester.getRect(
        find.byKey(const ValueKey('studio-preview-canvas')),
      );
      expect(canvas.width, greaterThan(350));
      expect(canvas.top, greaterThanOrEqualTo(0));
      expect(
        canvas.bottom,
        lessThan(
          tester.getTopLeft(find.byKey(const ValueKey('generate-preview'))).dy,
        ),
      );
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'design search previews an unselected design without enabling it',
    (tester) async {
      await open(tester);
      await tester.tap(find.byKey(const ValueKey('preview-my-product')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('preview-design-picker')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('studio-picker-search')),
        'annotation',
      );
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('studio-pick-sanaa-annotation')),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('generate-preview')));
      await tester.pumpAndSettle();
      final preview =
          calls.singleWhere((c) => c.method == 'adStudioPreview').arguments
              as Map;
      expect(preview['template'], 'sanaa-annotation');
      expect((state['settings']['channels']['groups']['templates'] as List), [
        'square-calm',
        'square-framed',
      ]);
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
    },
  );
  testWidgets(
    'refresh protects unsaved choices until the owner discards them',
    (tester) async {
      await open(tester);
      await visible(tester, find.byKey(const ValueKey('use-square-calm')));
      await tester.tap(find.byKey(const ValueKey('use-square-calm')));
      await tester.pumpAndSettle();
      expect(find.text('Save choices'), findsOneWidget);
      await tester.tap(find.byTooltip('Refresh studio'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Keep editing'));
      await tester.pumpAndSettle();
      expect(calls.where((c) => c.method == 'adStudio').length, 1);
      expect(find.text('Save choices'), findsOneWidget);
      await tester.tap(find.byTooltip('Refresh studio'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Discard and reload'));
      await tester.pumpAndSettle();
      expect(calls.where((c) => c.method == 'adStudio').length, 2);
      expect(find.text('Save choices'), findsNothing);
      expect(calls.where((c) => c.method == 'saveAdStudio'), isEmpty);
    },
  );
}
