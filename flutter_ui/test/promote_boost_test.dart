import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;
import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import '../lib/screens/promote/promote_screen.dart';
import '../lib/widgets/friendly_error.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  late List<Map<String, dynamic>> campaigns;
  late List<MethodCall> writes;
  late List<MethodCall> reviews;
  late List<Map<String, dynamic>> pickedMedia;
  bool unavailable = false;
  var shopScope = '8:3';
  bool previewUnavailable = false;
  double clipSeconds = 12;
  Map<String, dynamic>? replacement;
  final drafts = <String, Map<String, dynamic>>{};
  final catalogueScopes = <String?>[];
  bool targetsOffline = false;
  int readyGroups = 0;
  bool saveAsDraft = false;
  bool pitch = false;
  bool stalePlan = false;
  Completer<String>? planner;
  final planRequests = <MethodCall>[];
  bool declinePortraitOnce = false;
  Completer<void>? activation;
  Completer<void>? creation;
  final boundary = GlobalKey();

  setUp(() {
    shopScope = '8:3';
    previewUnavailable = false;
    clipSeconds = 12;
    replacement = null;
    drafts.clear();
    catalogueScopes.clear();
    targetsOffline = false;
    readyGroups = 0;
    saveAsDraft = false;
    pitch = false;
    stalePlan = false;
    planner = null;
    planRequests.clear();
    campaigns = [];
    writes = [];
    reviews = [];
    pickedMedia = [
      {
        'uri': 'content://fixture/a',
        'name': 'Shoe front',
        'mimeType': 'image/jpeg',
      },
      {
        'uri': 'content://fixture/b',
        'name': 'Shoe back',
        'mimeType': 'image/jpeg',
      },
    ];
    unavailable = false;
    declinePortraitOnce = false;
    activation = null;
    creation = null;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          switch (call.method) {
            case 'promoteCampaigns':
              if (unavailable) {
                throw PlatformException(
                  code: 'SERVER',
                  message: 'private-token raw stack',
                );
              }
              if (shopScope.isEmpty)
                throw PlatformException(code: 'PROMOTE_SCOPE');
              return {'scope': shopScope, 'campaigns': campaigns};
            case 'promoteAssetLibrary':
              return jsonEncode({
                'used_bytes': 12000000,
                'limit_bytes': 2000000000,
                'offers': [
                  {'title': 'Shoe launch', 'hours': 6},
                ],
              });
            case 'planPromoteAd':
              planRequests.add(call);
              return planner?.future;
            case 'promoteTargets':
              if (targetsOffline) throw PlatformException(code: 'OFFLINE');
              return [
                {
                  'id': 'tiktok',
                  'name': 'TikTok',
                  'ready': true,
                  'allowed': true,
                  'destination': 'TIKTOK',
                  'intervalMinutes': 30,
                },
                for (var i = 1; i <= readyGroups; i++)
                  {
                    'id': 'group-$i',
                    'name': 'Group $i',
                    'allowed': true,
                    'ready': true,
                    'intervalMinutes': 60,
                  },
                {
                  'id': 'group',
                  'name': 'Group',
                  'ready': false,
                  'allowed': false,
                  'destination': 'WHATSAPP_GROUP',
                },
                {
                  'id': 'held-group',
                  'name': 'Paused group',
                  'ready': true,
                  'allowed': true,
                  'paused': true,
                  'destination': 'WHATSAPP_GROUP',
                },
              ];
            case 'promoteEditorDrafts':
              return {
                'scope': shopScope,
                'drafts': [
                  for (final entry in drafts.entries)
                    {'id': entry.key, 'title': entry.value['title']},
                ],
              };
            case 'savePromoteEditorDraft':
              drafts[call.arguments['briefId']] = Map<String, dynamic>.from(
                jsonDecode(call.arguments['recipe']),
              );
              return true;
            case 'deletePromoteEditorDraft':
              drafts.remove(call.arguments['briefId']);
              return true;
            case 'promoteUploadContext':
              if (call.arguments?['draftId'] case final String id) {
                return {
                  'scope': shopScope,
                  'briefId': id,
                  'recipe': jsonEncode(drafts[id]),
                };
              }
              return {
                'scope': '8:3',
                'briefId': 'fake-brief',
                if (call.arguments?['copyId'] != null)
                  'recipe': jsonEncode({
                    'title': 'Copied ad',
                    'price': 'UGX 500',
                    'description': 'Details',
                    'hours': 3,
                    'align': 'left',
                    'design': 3,
                    'count': 5,
                    'media': [
                      {
                        'uri': 'content://fixture/img',
                        'name': 'Original',
                        'mimeType': 'image/png',
                      },
                    ],
                  }),
              };
            case 'promoteMediaInfo':
              return {
                'thumbnail': base64Decode(
                  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=',
                ),
                'width': 96,
                'height': 64,
                'frameRatio': 1.5,
                'duration': call.arguments['uri'] == 'content://fixture/clip'
                    ? clipSeconds
                    : 0.0,
              };
            case 'reviewOfferMovie':
              reviews.add(call);
              if (call.arguments['previewLabel'] == 'Portrait version' &&
                  declinePortraitOnce) {
                declinePortraitOnce = false;
                return null;
              }
              return 'content://fixture/review.mp4';
            case 'previewOfferDesign':
              if (previewUnavailable) throw PlatformException(code: 'RENDER');
              return base64Decode(
                'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=',
              );
            case 'pickAttachment':
              if (call.arguments['multiple'] == true) return pickedMedia;
              expect(call.arguments, {'mediaOnly': true});
              if (replacement != null) return replacement;
              return {
                'uri': 'content://fixture/poster',
                'name': 'Poster',
                'mimeType': 'image/png',
              };
            case 'savePromoteAsset':
              writes.add(call);
              if (saveAsDraft) {
                campaigns = [
                  {
                    'id': 'upload',
                    'name': 'Poster',
                    'status': 'DRAFT',
                    'targetAdCount': 1,
                    'durationMillis': 21600000,
                    'reviewKey': 'upload-key',
                    'allocation': [
                      {'label': 'TikTok @shop', 'count': 1},
                    ],
                  },
                ];
                return {'active': false, 'id': 'upload'};
              }
              return {
                'active': true,
                'usedBytes': 50,
                'limitBytes': 2000000000,
              };
            case 'promoteCatalog':
              catalogueScopes.add(call.arguments?['scope']);
              return [
                {
                  'id': 'cards',
                  'title': pitch ? 'Artemis Sneakers' : 'Business Cards',
                  if (pitch)
                    'groupIdea': {
                      'idea': 'Check the fit before the trip',
                      'reason': 'Let shoppers check before travelling.',
                      'check': 'Wait until you can check sizes.',
                      'angles': [
                        {
                          'opening': 'Do we have your size?',
                          'reply': 'Send ARTEMIS and your size',
                        },
                        {
                          'opening': 'Which colour do you want?',
                          'reply': 'Send a colour',
                        },
                      ],
                    },
                  'description': pitch ? 'Black sneakers' : 'Printed cards',
                  'priceUgx': 30000,
                  'type': 'PRODUCT',
                  'imageAvailable': true,
                },
                {
                  'id': 'badge',
                  'title': 'Staff badges',
                  'imageAvailable': true,
                },
                {
                  'id': 'stamp',
                  'title': 'Company stamp',
                  'imageAvailable': true,
                },
              ];
            case 'createPromoteCampaign':
              writes.add(call);
              if (creation != null) await creation!.future;
              return {'id': 'new'};
            case 'setPromoteCampaignStatus':
              writes.add(call);
              if (stalePlan) {
                campaigns = [
                  {...campaigns.single, 'reviewKey': 'fresh-plan'},
                ];
                throw PlatformException(
                  code: 'PROMOTE_STATUS',
                  message: 'Boost plan changed.',
                );
              }
              if (activation != null) await activation!.future;
              campaigns = campaigns
                  .map(
                    (c) => {...c, 'status': (call.arguments as Map)['status']},
                  )
                  .toList();
              return {'status': (call.arguments as Map)['status']};
          }
          return null;
        });
  });
  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  Future<void> open(
    WidgetTester tester, {
    double scale = 1,
    Size viewport = const Size(390, 844),
  }) async {
    if (Platform.environment['AMARA_BOOST_PREVIEW_DIR'] != null) {
      await tester.runAsync(() async {
        final fonts = {
          for (final family in [
            'Roboto',
            'CupertinoSystemText',
            'CupertinoSystemDisplay',
          ])
            family:
                '/opt/flutter/bin/cache/artifacts/material_fonts/Roboto-Regular.ttf',
          'MaterialIcons':
              '/opt/flutter/bin/cache/artifacts/material_fonts/MaterialIcons-Regular.otf',
          'packages/cupertino_icons/CupertinoIcons':
              '/root/.pub-cache/hosted/pub.dev/cupertino_icons-1.0.8/assets/CupertinoIcons.ttf',
        };
        for (final entry in fonts.entries) {
          final bytes = await File(entry.value).readAsBytes();
          await (FontLoader(
            entry.key,
          )..addFont(Future.value(ByteData.sublistView(bytes)))).load();
        }
      });
    }
    tester.view.physicalSize = viewport;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(
      RepaintBoundary(
        key: boundary,
        child: MaterialApp(
          debugShowCheckedModeBanner: false,
          builder: (context, child) => MediaQuery(
            data: MediaQuery.of(
              context,
            ).copyWith(textScaler: TextScaler.linear(scale)),
            child: child!,
          ),
          theme: ThemeData.dark(useMaterial3: true),
          home: const PromoteScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();
  }

  Future<void> capture(WidgetTester tester, String name) async {
    final directory = Platform.environment['AMARA_BOOST_PREVIEW_DIR'];
    if (directory == null) return;
    await tester.runAsync(() async {
      final render =
          boundary.currentContext!.findRenderObject()! as RenderRepaintBoundary;
      final image = await render.toImage(pixelRatio: 2);
      final data = await image.toByteData(format: ui.ImageByteFormat.png);
      await File(
        '$directory/$name.png',
      ).writeAsBytes(data!.buffer.asUint8List());
      image.dispose();
    });
  }

  Future<void> close(WidgetTester tester) async {
    await tester.pumpWidget(const SizedBox());
    await tester.pumpAndSettle();
  }

  Future<void> tapVisible(WidgetTester tester, Finder item) async {
    await tester.ensureVisible(item);
    await tester.tap(item);
    await tester.pumpAndSettle();
  }

  Map<String, dynamic> fixture(String status) {
    final now = DateTime.now().millisecondsSinceEpoch;
    return {
      'id': 'boost',
      'name': 'Business Cards boost',
      'primaryListingId': 'cards',
      'status': status,
      'startsAtMillis': now,
      'endsAtMillis': now + 10800000,
      'durationMillis': 10800000,
      'targetAdCount': 6,
      'reviewKey': 'original-plan',
      'allocation': [
        for (var i = 1; i <= 6; i++) {'label': 'Group $i', 'count': 1},
        {'label': 'TikTok @shop', 'count': 0},
        {'supportId': 'badge', 'count': 1},
        {'supportId': 'stamp', 'count': 0},
      ],
      'verified': status == 'DRAFT' ? 0 : 2,
      'pending': status == 'DRAFT' ? 6 : 4,
      'receipts': [
        if (status != 'DRAFT')
          {
            'index': 0,
            'outcome': 'VERIFIED',
            'destination': 'TIKTOK',
            'targetId': 'tiktok',
          },
      ],
    };
  }

  testWidgets(
    'create with Amara previews choices and starts only the approved design',
    (tester) async {
      await open(tester);
      Future<void> tap(Finder finder) async {
        await tester.ensureVisible(finder);
        await tester.tap(finder);
        await tester.pumpAndSettle();
      }

      await tap(find.text('Create an ad'));
      await tap(find.text('Advanced editor'));
      await tap(find.text('Create with Amara'));
      await tap(find.text('Add campaign media'));
      await tap(find.text('Add logo (optional)'));
      await tester.enterText(find.byType(TextField).first, 'Handmade bags');
      await tap(find.text('20 designs'));
      await tap(find.text('Center'));
      await tap(find.text('Preview designs'));
      await tap(find.byTooltip('Previous design'));
      expect(find.text('Bold · 20 of 20'), findsOneWidget);
      expect(writes, isEmpty);
      expect(find.text('Review destinations'), findsNothing);
      await tap(find.text('Review video'));
      expect(writes, isEmpty);
      await tap(find.text('Review destinations'));
      expect(
        writes.single.arguments['reviewedMovie'],
        'content://fixture/review.mp4',
      );
      expect(writes.single.arguments['design'], 19);
      expect(writes.single.arguments['align'], 'center');
      expect(writes.single.arguments['logo'], 'content://fixture/poster');
    },
  );

  testWidgets('scene reorder and pacing invalidate the approved movie', (
    tester,
  ) async {
    await open(tester);
    Future<void> tap(Finder finder) async {
      await tester.ensureVisible(finder);
      await tester.tap(finder);
      await tester.pumpAndSettle();
    }

    await tap(find.text('Create an ad'));
    await tap(find.text('Advanced editor'));
    await tap(find.text('Create with Amara'));
    await tap(find.text('Add campaign media'));
    await tap(find.text('Preview designs'));
    await tap(find.text('Review video'));
    expect(reviews.single.arguments['sources'], [
      'content://fixture/a',
      'content://fixture/b',
    ]);
    expect(find.text('Review destinations'), findsOneWidget);
    await tap(find.byTooltip('Move scene 2 earlier'));
    expect(
      find.text('Review destinations'),
      findsOneWidget,
    ); // Disabled until a new preview.
    expect(
      tester
          .widget<FilledButton>(
            find.widgetWithText(FilledButton, 'Review destinations'),
          )
          .onPressed,
      isNull,
    );
    await tap(find.text('2.5 seconds per photo'));
    await tap(find.text('4.0 seconds per photo').last);
    await tap(find.text('Preview designs'));
    await tap(find.text('Review video'));
    expect(reviews.last.arguments['sources'], [
      'content://fixture/b',
      'content://fixture/a',
    ]);
    expect(reviews.last.arguments['photoSeconds'], 4.0);
    await tap(find.text('Review destinations'));
    expect(writes.single.arguments['sources'], [
      'content://fixture/b',
      'content://fixture/a',
    ]);
    expect(writes.single.arguments['photoSeconds'], 4.0);
  });

  testWidgets(
    'framing and canvas edits require both approved exports and survive into the brief',
    (tester) async {
      await open(tester);
      tester.view.physicalSize = const Size(320, 800);
      Future<void> tap(Finder f) async {
        expect(f, findsOneWidget, reason: 'Missing control: $f');
        await tester.ensureVisible(f);
        await tester.tap(f);
        await tester.pumpAndSettle();
      }

      await tap(find.text('Create an ad'));
      await tap(find.text('Advanced editor'));
      await tap(find.text('Create with Amara'));
      await tap(find.text('Add campaign media'));
      await tap(find.text('Portrait · 9:16'));
      await tap(find.text('Landscape · 16:9').last);
      await tester.ensureVisible(find.byType(ReorderableListView));
      await tester.pumpAndSettle();
      await tap(find.byTooltip('Edit scene 1'));
      await tap(find.text('Fill frame'));
      await tap(find.text('Rotate · 0°'));
      final zoom = tester.widget<Slider>(find.byType(Slider).first);
      zoom.onChanged!(1.4);
      await tester.pumpAndSettle();
      await tap(find.text('Apply edits'));
      await tap(find.text('Preview designs'));
      await tap(find.text('Review video'));
      expect(writes, isEmpty);
      expect(find.text('Review portrait version'), findsOneWidget);
      await tap(find.text('Review portrait version'));
      expect(reviews[0].arguments['aspect'], 'landscape');
      expect(reviews[1].arguments['aspect'], 'portrait');
      await tester.enterText(
        find.byWidgetPredicate(
          (w) => w is TextField && w.decoration?.labelText == 'Call to action',
        ),
        'Message us',
      );
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Review destinations'),
            )
            .onPressed,
        isNull,
      );
      await tap(find.text('Preview designs'));
      await tap(find.text('Review video'));
      await tap(find.text('Review portrait version'));
      await tap(find.text('Review destinations'));
      final brief = writes.single.arguments;
      expect(brief['layoutVersion'], 3);
      expect(brief['aspect'], 'landscape');
      expect(brief['reviewedPortrait'], isNotNull);
      expect(brief['media'][0]['rotate'], 90);
      expect(brief['media'][0]['fit'], 'cover');
      expect(brief['media'][0]['zoom'], 1.4);
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets(
    'a supplied video can be trimmed before its required movie review',
    (tester) async {
      pickedMedia = [
        {
          'uri': 'content://fixture/clip',
          'name': 'Product clip',
          'mimeType': 'video/mp4',
        },
      ];
      await open(tester);
      Future<void> tap(Finder f) async {
        expect(f, findsOneWidget, reason: 'Missing control: $f');
        await tester.ensureVisible(f);
        await tester.tap(f);
        await tester.pumpAndSettle();
      }

      await tap(find.text('Create an ad'));
      await tap(find.text('Advanced editor'));
      await tap(find.text('Create with Amara'));
      await tap(find.text('Add campaign media'));
      await tap(find.byTooltip('Edit scene 1'));
      tester.widget<RangeSlider>(find.byType(RangeSlider)).onChanged!(
        const RangeValues(2, 7),
      );
      await tester.pumpAndSettle();
      await tap(find.text('Apply edits'));
      await tap(find.text('Preview designs'));
      await tap(find.text('Review video'));
      await tap(find.text('Review destinations'));
      expect(writes.single.arguments['media'][0]['trimStart'], 2);
      expect(writes.single.arguments['media'][0]['trimEnd'], 7);
    },
  );

  testWidgets('copying a launched design opens an independent brief', (
    tester,
  ) async {
    campaigns = [
      {...fixture('ACTIVE'), 'canCopyDesign': true},
    ];
    await open(tester);
    await tester.ensureVisible(find.text('Create a copy'));
    await tester.tap(find.text('Create a copy'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Edit & effects'));
    await tester.tap(find.text('Edit & effects'));
    await tester.pumpAndSettle();
    expect(find.text('Copied ad'), findsOneWidget);
    await tester.ensureVisible(find.text('Preview designs'));
    await tester.tap(find.text('Preview designs'));
    await tester.pumpAndSettle();
    expect(find.text('Gallery · 4 of 5'), findsOneWidget);
    await tester.ensureVisible(find.text('Review video'));
    await tester.tap(find.text('Review video'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Review destinations'));
    await tester.tap(find.text('Review destinations'));
    await tester.pumpAndSettle();
    expect(writes.single.arguments['briefId'], 'fake-brief');
    expect(campaigns.single['id'], 'boost');
  });

  testWidgets(
    'saving an upload shows the actual destinations and declining leaves it a draft',
    (tester) async {
      saveAsDraft = true;
      await open(tester);
      await tapVisible(tester, find.text('Create an ad'));
      await tapVisible(tester, find.text('Use a finished ad'));
      await tapVisible(tester, find.text('Review destinations'));
      expect(find.textContaining('TikTok @shop · 1 ad'), findsOneWidget);
      await tapVisible(tester, find.text('Not now'));
      expect(writes.single.method, 'savePromoteAsset');
      expect(campaigns.single['status'], 'DRAFT');
      await tapVisible(tester, find.text('Start boost'));
      await tapVisible(tester, find.text('Start boost').last);
      expect(writes.last.arguments['reviewKey'], 'upload-key');
      expect(campaigns.single['status'], 'ACTIVE');
      await close(tester);
    },
  );

  testWidgets('finished ad is ready immediately after picking one file', (
    tester,
  ) async {
    await open(tester);
    await tester.tap(find.text('Create an ad'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Use a finished ad'));
    await tester.pumpAndSettle();
    expect(find.byType(TextField), findsNothing);
    await tester.tap(find.text('Review destinations'));
    await tester.pumpAndSettle();
    expect(writes.single.arguments['title'], 'Poster');
    expect(writes.single.arguments['hours'], 6);
  });

  testWidgets(
    'uploaded poster preserves offer details for destination review',
    (tester) async {
      await open(tester);
      await tester.tap(find.text('Create an ad'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Use a finished ad'));
      await tester.pumpAndSettle();
      expect(find.byType(TextField), findsNothing);
      await tester.ensureVisible(find.text('Edit caption'));
      await tester.tap(find.text('Edit caption'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, 'Salon booking');
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Review destinations'));
      await tester.tap(find.text('Review destinations'));
      await tester.pumpAndSettle();
      expect(writes.single.method, 'savePromoteAsset');
      expect(writes.single.arguments['scope'], '8:3');
      expect(writes.single.arguments['hours'], 6);
      expect(writes.single.arguments['title'], 'Salon booking');
    },
  );

  testWidgets(
    'new boost defaults to three hours and excludes unavailable destinations',
    (tester) async {
      await open(tester);
      await tester.tap(find.text('Choose an item'));
      await tester.pumpAndSettle();
      expect(find.text('3 hours'), findsOneWidget);
      expect(find.text('Make it yours'), findsOneWidget);
      expect(find.byType(CupertinoSwitch), findsNWidgets(3));
      final held = tester.widget<CupertinoSwitch>(
        find.descendant(
          of: find.ancestor(
            of: find.text('Paused group'),
            matching: find.byType(ListTile),
          ),
          matching: find.byType(CupertinoSwitch),
        ),
      );
      expect(held.value, isFalse);
      expect(held.onChanged, isNull);
      expect(tester.takeException(), isNull);
      await capture(tester, 'new-boost');
      await tester.tap(find.text('Create boost'));
      await tester.pumpAndSettle();
      final args = writes.single.arguments as Map;
      expect(args['durationHours'], 3);
      expect(args['targetAdCount'], 6);
      expect(args['primaryListingId'], 'cards');
      expect(args['targetIds'], ['tiktok']);
      expect(args['name'], 'Business Cards boost');
      await close(tester);
    },
  );
  testWidgets(
    'six groups before TikTok show zero and recalculate as the count changes',
    (tester) async {
      readyGroups = 6;
      await open(tester);
      await tapVisible(tester, find.text('Choose an item'));
      expect(find.textContaining('Choose at least 7 ads'), findsOneWidget);
      expect(find.text('0 ads · 30 min minimum gap'), findsOneWidget);
      await capture(tester, 'allocation');
      await tester.enterText(find.byType(TextFormField).first, '7');
      await tester.pumpAndSettle();
      expect(find.textContaining('Choose at least 7 ads'), findsNothing);
      expect(find.text('1 ad · 30 min minimum gap'), findsOneWidget);
      expect(writes, isEmpty);
      await close(tester);
    },
  );

  testWidgets(
    'Amara explains a WhatsApp idea without creating or activating a boost',
    (tester) async {
      pitch = true;
      await open(tester, viewport: const Size(360, 740), scale: 1.3);
      await tapVisible(tester, find.text('Choose an item'));
      await tapVisible(tester, find.text('Check the fit before the trip'));
      expect(find.text('Wait until you can check sizes.'), findsOneWidget);
      expect(find.text('Send ARTEMIS and your size'), findsOneWidget);
      expect(find.text('Which colour do you want?'), findsOneWidget);
      await capture(tester, 'pitch');
      expect(tester.takeException(), isNull);
      expect(writes, isEmpty);
      await close(tester);
    },
  );

  testWidgets('changed audience reloads without retrying activation', (
    tester,
  ) async {
    campaigns = [fixture('DRAFT')];
    stalePlan = true;
    await open(tester);
    await tapVisible(tester, find.text('Start boost'));
    await tapVisible(tester, find.text('Start boost').last);
    expect(find.textContaining('The plan changed.'), findsOneWidget);
    expect(writes.single.arguments['reviewKey'], 'original-plan');
    expect(campaigns.single['status'], 'DRAFT');
    stalePlan = false;
    await tapVisible(tester, find.text('Start boost'));
    expect(writes.length, 1);
    await tapVisible(tester, find.text('Start boost').last);
    expect(writes.last.arguments['reviewKey'], 'fresh-plan');
    await close(tester);
  });

  testWidgets('rapid creation taps save only one draft before the next frame', (
    tester,
  ) async {
    creation = Completer<void>();
    await open(tester);
    await tester.tap(find.text('Choose an item'));
    await tester.pumpAndSettle();
    final create = tester
        .widget<FilledButton>(
          find.ancestor(
            of: find.text('Create boost'),
            matching: find.byType(FilledButton),
          ),
        )
        .onPressed!;
    create();
    create();
    await tester.pump();
    expect(
      writes.where((call) => call.method == 'createPromoteCampaign'),
      hasLength(1),
    );
    creation!.complete();
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    await close(tester);
  });
  testWidgets('progress shows only verified ads as live and fits a phone', (
    tester,
  ) async {
    campaigns = [fixture('ACTIVE')];
    await open(tester);
    expect(find.text('2 of 6 verified'), findsOneWidget);
    expect(find.text('Verified posts on this phone · 2'), findsOneWidget);
    expect(find.text('Pause'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await capture(tester, 'boost-progress');
    await close(tester);
  });
  testWidgets('saved offers display the shop quota and saved duration', (
    tester,
  ) async {
    await open(tester);
    await tester.tap(find.byTooltip('Saved offers'));
    await tester.pumpAndSettle();
    expect(find.text('12.0 MB used of 2.00 GB'), findsOneWidget);
    expect(find.text('Shoe launch'), findsOneWidget);
    expect(find.text('Saved · 6-hour brief'), findsOneWidget);
    expect(writes, isEmpty);
  });

  testWidgets('pause, decline resume, resume and stop preserve user intent', (
    tester,
  ) async {
    campaigns = [fixture('ACTIVE')];
    await open(tester);
    Future<void> tap(Finder control) async {
      await tester.ensureVisible(control);
      await tester.tap(control);
      await tester.pumpAndSettle();
    }

    await tap(find.text('Pause'));
    expect(writes.last.arguments['status'], 'PAUSED');
    await tap(find.text('Resume'));
    await tap(find.text('Not now'));
    expect(writes, hasLength(1));
    expect(find.text('Resume'), findsOneWidget);
    await tap(find.text('Resume'));
    await tap(find.text('Start boost').last);
    expect(writes.last.arguments['status'], 'ACTIVE');
    await tap(find.byTooltip('Stop boost'));
    expect(writes.map((c) => c.arguments['status']), [
      'PAUSED',
      'ACTIVE',
      'CANCELLED',
    ]);
    expect(find.text('Pause'), findsNothing);
  });

  testWidgets('completed receipts are visible when destinations are offline', (
    tester,
  ) async {
    targetsOffline = true;
    campaigns = [
      fixture('COMPLETED'),
      {...fixture('COMPLETED'), 'id': 'other', 'verified': 0},
    ];
    await open(tester);
    expect(find.text('Verified posts on this phone · 2'), findsOneWidget);
    expect(find.text('2 of 6 verified'), findsOneWidget);
    expect(find.text('Couldn’t load Promote'), findsNothing);
    await close(tester);
  });

  testWidgets('instant draft and collage review work while AI is pending', (
    tester,
  ) async {
    await open(tester);
    Future<void> tap(String label) async {
      final item = find.text(label);
      await tester.ensureVisible(item);
      await tester.tap(item);
      await tester.pumpAndSettle();
    }

    await tap('Create an ad');
    await tap('Choose photos & videos');
    expect(planRequests, isEmpty);
    await tap('Collage');
    await tester.pump(const Duration(milliseconds: 220));
    await tester.pump();
    expect(find.byType(TextField), findsOneWidget);
    planner = Completer<String>();
    await tester.enterText(find.byType(TextField), 'Canvas shoes. UGX 45,000');
    await tester.pump(const Duration(milliseconds: 1200));
    await tester.pump();
    expect(planRequests, hasLength(1));
    expect(
      planRequests.single.arguments['assets'][0].containsKey('uri'),
      isFalse,
    );
    final review = find.text('Review ad');
    await tester.ensureVisible(review);
    await tester.tap(review);
    await tester.pumpAndSettle();
    expect(reviews.single.arguments.containsKey('draftPreview'), isFalse);
    expect(reviews.single.arguments['arrangement'], 'collage');
    expect(reviews.single.arguments['price'], 'UGX 45,000');
    expect(writes, isEmpty);
    planner!.complete(jsonEncode({'variants': [], 'assisted': true}));
    await tester.pump();
    await tap('Review destinations');
    expect(writes.single.arguments['captionOrder'], 'title-price-details');
    expect(
      writes.single.arguments['reviewedMovie'],
      'content://fixture/review.mp4',
    );
    await close(tester);
  });

  testWidgets(
    'instant draft keeps product headline and amount-first price while AI waits',
    (tester) async {
      await open(tester);
      await tester.tap(find.text('Create an ad'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Choose photos & videos'));
      await tester.pumpAndSettle();
      planner = Completer<String>();
      await tester.enterText(
        find.byType(TextField),
        'New stock. Pink Hummel shoes. Glitter finish. 100,000/=.',
      );
      await tester.pump(const Duration(milliseconds: 1200));
      await tester.pump();
      await tester.ensureVisible(find.text('Review ad'));
      await tester.tap(find.text('Review ad'));
      await tester.pumpAndSettle();
      expect(planRequests, hasLength(1));
      expect(reviews.single.arguments['title'], 'Pink Hummel shoes');
      expect(reviews.single.arguments['price'], '100,000/=');
      expect(
        reviews.single.arguments['description'],
        'New stock. Pink Hummel shoes. Glitter finish. 100,000/=.',
      );
      expect(writes, isEmpty);
      planner!.complete(jsonEncode({'variants': [], 'assisted': false}));
      await tester.pump();
      await close(tester);
    },
  );

  testWidgets('a failed render can retry in place before review', (
    tester,
  ) async {
    await open(tester);
    await tapVisible(tester, find.text('Create an ad'));
    previewUnavailable = true;
    await tapVisible(tester, find.text('Choose photos & videos'));
    expect(find.text('Retry preview'), findsOneWidget);
    expect(
      tester
          .widget<FilledButton>(find.widgetWithText(FilledButton, 'Review ad'))
          .onPressed,
      isNull,
    );
    previewUnavailable = false;
    await tapVisible(tester, find.text('Retry preview'));
    await tapVisible(tester, find.text('Review ad'));
    expect(reviews, hasLength(1));
    expect(writes, isEmpty);
    await close(tester);
  });

  testWidgets(
    'local layout variant is included in the advanced design picker',
    (tester) async {
      await open(tester);
      for (final label in [
        'Create an ad',
        'Choose photos & videos',
        'Picture in picture',
        'Edit & effects',
        'Preview designs',
      ]) {
        await tapVisible(tester, find.text(label));
      }
      expect(find.text('Split · 8 of 10'), findsOneWidget);
      await close(tester);
    },
  );

  testWidgets(
    'unknown duration can be retried and clips below encoder minimum stay editable',
    (tester) async {
      clipSeconds = 0;
      pickedMedia = [
        {
          'uri': 'content://fixture/clip',
          'mimeType': 'video/mp4',
          'name': 'Clip',
        },
      ];
      await open(tester);
      await tapVisible(tester, find.text('Create an ad'));
      await tapVisible(tester, find.text('Choose photos & videos'));
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Review ad'),
            )
            .onPressed,
        isNull,
      );
      clipSeconds = .3;
      await tapVisible(tester, find.text('Check clips again'));
      expect(
        find.text('Use at least half a second from each clip.'),
        findsOneWidget,
      );
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Review ad'),
            )
            .onPressed,
        isNull,
      );
      expect(writes, isEmpty);
      await close(tester);
    },
  );

  testWidgets('resetting framing preserves the current clip trim', (
    tester,
  ) async {
    pickedMedia = [
      {
        'uri': 'content://fixture/clip',
        'mimeType': 'video/mp4',
        'name': 'Clip',
      },
    ];
    await open(tester);
    await tapVisible(tester, find.text('Create an ad'));
    await tapVisible(tester, find.text('Choose photos & videos'));
    await tapVisible(tester, find.bySemanticsLabel(RegExp('Edit scene 1')));
    await tapVisible(tester, find.text('Crop, trim & frame'));
    tester.widget<RangeSlider>(find.byType(RangeSlider)).onChanged!(
      const RangeValues(2, 4),
    );
    await tester.pump();
    await tapVisible(tester, find.text('Reset framing'));
    await tapVisible(tester, find.text('Apply edits'));
    await tester.pump(const Duration(milliseconds: 220));
    await tester.pump();
    await tapVisible(tester, find.text('Review ad'));
    final clip = reviews.single.arguments['media'][0];
    expect(clip['trimStart'], 2.0);
    expect(clip['trimEnd'], 4.0);
    await close(tester);
  });

  testWidgets('creation and review fit a small phone at large text', (
    tester,
  ) async {
    await open(tester, scale: 1.8, viewport: const Size(320, 568));
    for (final label in [
      'Create an ad',
      'Choose photos & videos',
      'Picture in picture',
      'Edit & effects',
      'Preview designs',
      'Review video',
    ]) {
      await tapVisible(tester, find.text(label));
      expect(tester.takeException(), isNull);
    }
    expect(reviews, hasLength(1));
    expect(writes, isEmpty);
    await close(tester);
  });

  testWidgets('short videos offer only edits that can be applied', (
    tester,
  ) async {
    clipSeconds = .8;
    pickedMedia = [
      {
        'uri': 'content://fixture/clip',
        'mimeType': 'video/mp4',
        'name': 'Short clip',
      },
    ];
    await open(tester);
    await tapVisible(tester, find.text('Create an ad'));
    await tapVisible(tester, find.text('Choose photos & videos'));
    await tapVisible(tester, find.bySemanticsLabel(RegExp('Edit scene 1')));
    expect(find.text('Crop, trim & frame'), findsOneWidget);
    expect(find.text('Split clip at midpoint'), findsNothing);
    await close(tester);
  });

  testWidgets(
    'replacing a photo with an existing clip initializes both trims',
    (tester) async {
      final clip = {
        'uri': 'content://fixture/clip',
        'mimeType': 'video/mp4',
        'name': 'Clip',
      };
      pickedMedia = [clip, pickedMedia.first];
      replacement = clip;
      await open(tester);
      await tapVisible(tester, find.text('Create an ad'));
      await tapVisible(tester, find.text('Choose photos & videos'));
      await tapVisible(tester, find.bySemanticsLabel(RegExp('Edit scene 2')));
      await tapVisible(tester, find.text('Replace image or clip'));
      await tapVisible(tester, find.text('Review ad'));
      final scenes = reviews.single.arguments['media'] as List;
      expect(scenes.map((scene) => scene['trimEnd']), [6.0, 6.0]);
      expect(scenes[0]['sceneId'], isNot(scenes[1]['sceneId']));
      expect(writes, isEmpty);
      await close(tester);
    },
  );

  for (final scratch in [true, false]) {
    testWidgets(
      'saved ${scratch ? "scratch" : "finished"} draft survives editor recreation',
      (tester) async {
        await open(tester);
        await tapVisible(tester, find.text('Create an ad'));
        await tapVisible(
          tester,
          find.text(scratch ? 'Choose photos & videos' : 'Use a finished ad'),
        );
        if (scratch) {
          await tapVisible(tester, find.text('Picture in picture'));
          await tester.pump(const Duration(milliseconds: 220));
          await tester.pump();
          await tapVisible(tester, find.text('Review ad'));
        }
        await tapVisible(tester, find.text('Save draft & close'));
        expect(writes, isEmpty);
        expect(drafts.values.single.containsKey('reviewedMovie'), isFalse);
        await close(tester);
        await open(tester);
        await tapVisible(tester, find.text('Create an ad'));
        await tapVisible(tester, find.text('Continue saved draft'));
        if (scratch) {
          expect(find.text('Review destinations'), findsNothing);
          await tapVisible(tester, find.text('Review ad'));
          expect(reviews.last.arguments['design'], 7);
          expect(reviews.last.arguments['arrangement'], 'pip');
        }
        await tapVisible(tester, find.text('Review destinations'));
        expect(writes.single.arguments['briefId'], 'fake-brief');
        await close(tester);
      },
    );
  }

  testWidgets('losing shop verification removes cached history and catalogue', (
    tester,
  ) async {
    campaigns = [fixture('ACTIVE')];
    await open(tester);
    expect(find.text('Business Cards boost'), findsOneWidget);
    shopScope = '';
    await tapVisible(tester, find.byTooltip('Refresh'));
    expect(find.text('Business Cards boost'), findsNothing);
    campaigns = [];
    shopScope = '9:4';
    await tapVisible(tester, find.text('Try again'));
    expect(find.text('Choose an item'), findsOneWidget);
    expect(catalogueScopes, ['8:3', '9:4']);
    await close(tester);
  });

  testWidgets('load error hides backend details and retry recovers', (
    tester,
  ) async {
    unavailable = true;
    await open(tester);
    expect(find.textContaining('private-token'), findsNothing);
    expect(find.text('Try again'), findsOneWidget);
    unavailable = false;
    declinePortraitOnce = false;
    await tester.tap(find.text('Try again'));
    await tester.pumpAndSettle();
    expect(find.text('Choose an item'), findsOneWidget);
    await close(tester);
  });
  testWidgets('start requires confirmation and only submits once', (
    tester,
  ) async {
    campaigns = [fixture('DRAFT')];
    activation = Completer<void>();
    await open(tester);
    await tester.tap(find.text('Start boost'));
    await tester.pumpAndSettle();
    expect(find.byType(CupertinoAlertDialog), findsOneWidget);
    expect(find.textContaining('TikTok @shop · 0 ads'), findsOneWidget);
    await capture(tester, 'confirmation');
    expect(
      find.textContaining('Supporting item · Company stamp · 0 ads'),
      findsOneWidget,
    );
    expect(writes, isEmpty);
    await tester.tap(find.text('Start boost').last);
    await tester.pump(const Duration(milliseconds: 400));
    expect(writes.length, 1);
    expect(writes.single.arguments['reviewKey'], 'original-plan');
    activation!.complete();
    await tester.pumpAndSettle();
    expect(find.text('Pause'), findsOneWidget);
    await close(tester);
  });
  testWidgets('active boost identifies the account needed to continue', (
    tester,
  ) async {
    campaigns = [
      {
        ...fixture('ACTIVE'),
        'neededTikTokAccount': '@shop',
        'nextAdAt': DateTime.now().millisecondsSinceEpoch,
      },
    ];
    await open(tester);
    expect(
      find.text('Switch TikTok to @shop to continue this boost.'),
      findsOneWidget,
    );
    expect(find.textContaining('Next ad'), findsNothing);
    expect(writes, isEmpty);
    await close(tester);
  });

  testWidgets('boost controls fit large accessibility text', (tester) async {
    campaigns = [fixture('ACTIVE')];
    await open(tester, scale: 1.6);
    expect(tester.takeException(), isNull);
    await tester.tap(find.byTooltip('New boost'));
    await tester.pumpAndSettle();
    expect(find.text('Create boost'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await capture(tester, 'new-boost-large-text');
    await close(tester);
  });
  testWidgets('held delivery explains the interval without a replay control', (
    tester,
  ) async {
    campaigns = [
      {
        ...fixture('ACTIVE'),
        'verified': 0,
        'held': 1,
        'pending': 5,
        'receipts': [
          {
            'index': 0,
            'outcome': 'HELD',
            'destination': 'TIKTOK',
            'targetId': '@sanaa.cards',
            'detail': 'Minimum account post interval not reached',
          },
        ],
      },
    ];
    await open(tester, scale: 1.6);
    await tester.scrollUntilVisible(
      find.text('Activity').hitTestable(),
      160,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Activity'));
    await tester.pumpAndSettle();
    expect(
      find.textContaining('Held by the account’s posting interval.'),
      findsOneWidget,
    );
    expect(find.textContaining('Minimum account post interval'), findsNothing);
    expect(find.text('Try again'), findsNothing);
    expect(tester.takeException(), isNull);
    await close(tester);
  });
  testWidgets('a battery-held draft explains charging and cannot start', (
    tester,
  ) async {
    campaigns = [
      {
        ...fixture('DRAFT'),
        'activationBlocker':
            'Charge this phone to at least 16% before starting or resuming a boost.',
      },
    ];
    await open(tester);
    expect(
      find.text(
        'Charge this phone to at least 16% before starting or resuming a boost.',
      ),
      findsOneWidget,
    );
    await tester.ensureVisible(find.text('Start boost'));
    final button = tester.widget<FilledButton>(
      find.widgetWithText(FilledButton, 'Start boost'),
    );
    expect(button.onPressed, isNull);
    expect(writes, isEmpty);
  });

  test('friendly errors keep actionable guidance and hide raw details', () {
    expect(
      friendlyError(
        PlatformException(
          code: 'X',
          message: 'signed shop unavailable in Terminal',
        ),
      ),
      contains('Open Terminal'),
    );
    expect(
      friendlyError(TimeoutException('private trace')),
      isNot(contains('private trace')),
    );
    expect(
      friendlyError(
        PlatformException(code: 'X', message: 'daily cap exceeded'),
      ),
      contains('fewer ads'),
    );
  });
}
