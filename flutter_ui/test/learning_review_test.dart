import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/learning_review_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  Map<String,dynamic> status({bool enabled=false})=>{'businessVerified':true,'businessName':'Business A','enabled':enabled,'automatic_changes':false,'production_score':null};
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  testWidgets('opening does not record and confirmation requires explicit opt in', (tester) async {
    final calls=<String>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      calls.add(call.method);return jsonEncode(status(enabled:call.method=='allowReceiptLearning'));
    });
    await tester.pumpWidget(const MaterialApp(home:LearningReviewScreen()));await tester.pumpAndSettle();
    expect(calls,['learningReviewStatus']);
    expect(tester.widget<FilledButton>(find.widgetWithText(FilledButton,'Confirm recording with screen lock')).onPressed,isNull);
    await tester.ensureVisible(find.byType(CheckboxListTile));await tester.pumpAndSettle();await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Confirm recording with screen lock'));await tester.pumpAndSettle();await tester.tap(find.text('Confirm recording with screen lock'));await tester.pumpAndSettle();
    expect(calls,['learningReviewStatus','allowReceiptLearning']);expect(find.text('Receipt observations are recording locally.'),findsOneWidget);
    expect(find.textContaining('No causes, reliability score'),findsOneWidget);
  });
  testWidgets('stop stays available when identity is unavailable and read fails', (tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='stopReceiptLearning')return jsonEncode({'stopped':true});
      throw PlatformException(code:'UNAVAILABLE');
    });
    await tester.pumpWidget(const MaterialApp(home:LearningReviewScreen()));await tester.pumpAndSettle();
    expect(find.textContaining('unavailable, not zero'),findsOneWidget);
    await tester.ensureVisible(find.text('Stop all receipt observations'));await tester.pumpAndSettle();await tester.tap(find.text('Stop all receipt observations'));await tester.pumpAndSettle();
    expect(find.textContaining('recording stopped'),findsOneWidget);
  });
  testWidgets('late approval cannot revive recording after stop', (tester) async {
    final grant=Completer<String>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='allowReceiptLearning')return grant.future;
      if(call.method=='stopReceiptLearning')return jsonEncode({'stopped':true});
      return jsonEncode(status());
    });
    await tester.pumpWidget(const MaterialApp(home:LearningReviewScreen()));await tester.pumpAndSettle();
    await tester.ensureVisible(find.byType(CheckboxListTile));await tester.pumpAndSettle();await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Confirm recording with screen lock'));await tester.pumpAndSettle();await tester.tap(find.text('Confirm recording with screen lock'));await tester.pump();
    await tester.scrollUntilVisible(find.text('Stop all receipt observations'),200,scrollable:find.byType(Scrollable).first);await tester.tap(find.text('Stop all receipt observations'));await tester.pumpAndSettle();
    grant.complete(jsonEncode(status(enabled:true)));await tester.pumpAndSettle();
    expect(find.textContaining('recording stopped'),findsOneWidget);expect(find.text('Receipt observations are recording locally.'),findsNothing);
  });
  testWidgets('unavailable review and unconfirmed stop do not show zero or off', (tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='stopReceiptLearning')throw PlatformException(code:'SAVE_FAILED');
      return jsonEncode({...status(enabled:true),'reviewUnavailable':true});
    });
    await tester.pumpWidget(const MaterialApp(home:LearningReviewScreen()));await tester.pumpAndSettle();
    expect(find.textContaining('counts are unknown'),findsOneWidget);expect(find.textContaining('Last 7 days: 0'),findsNothing);
    await tester.ensureVisible(find.text('Stop all receipt observations'));await tester.pumpAndSettle();await tester.tap(find.text('Stop all receipt observations'));await tester.pumpAndSettle();
    expect(find.textContaining('Do not assume recording is off'),findsOneWidget);expect(find.textContaining('recording stopped'),findsNothing);
  });
  testWidgets('policy category is a reported observation, never a verified cause', (tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async => jsonEncode({
      ...status(enabled:true),'report':{'recorded_work':1,'by_kind':[{'kind':'YOUTUBE_SHORT_PUBLISH','verified':0,'failed':0,'uncertain':0,'blocked':1,'unknown':0,
        'reported_failure_codes':{'POLICY_BLOCKED':1}}]}
    }));
    await tester.pumpWidget(const MaterialApp(home:LearningReviewScreen()));await tester.pumpAndSettle();
    await tester.ensureVisible(find.textContaining('Policy hold reported'));await tester.pumpAndSettle();
    expect(find.textContaining('Policy hold reported: 1'),findsOneWidget);
    expect(find.textContaining('not a verified cause'),findsOneWidget);
    expect(find.textContaining('YouTube Shorts'),findsOneWidget);
  });

}
