import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/business_draft_practice_panel.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  const id='00000000-0000-4000-8000-000000000001';
  const screen=MaterialApp(home:Scaffold(body:SingleChildScrollView(child:BusinessDraftPracticePanel(businessId:id,revision:2))));
  Map<String,dynamic> status(bool enabled)=>{'mode':'PRACTICE_ONLY','enabled':enabled,'recording_status':enabled ? 'ACTIVE' : 'NOT_ENABLED',
    'report':{'requests':3,'blocked':1,'failed':0,'model_attempted':2,'draft_stored':1,'pending':1}};
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  Future<void> open(WidgetTester tester) async {
    await tester.pumpWidget(screen);await tester.pumpAndSettle();
    await tester.tap(find.text('Local practice diagnostics'));await tester.pumpAndSettle();
  }
  testWidgets('read errors remain unavailable rather than fake zero counts',(tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async { throw PlatformException(code:'UNAVAILABLE'); });
    await open(tester);
    expect(find.text('Practice counters are unavailable, not zero.'),findsOneWidget);
    expect(find.textContaining('0 requests'),findsNothing);
  });
  testWidgets('practice opt-in requires checkbox and native owner confirmation',(tester) async {
    final calls=<MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      calls.add(call);
      if(call.method=='businessDraftPracticeStatus')return jsonEncode(status(false));
      if(call.method=='allowBusinessDraftPractice')return jsonEncode(status(true));
      throw StateError('Unexpected method');
    });
    await open(tester);
    final button=find.widgetWithText(OutlinedButton,'Confirm practice recording with screen lock');
    expect(tester.widget<OutlinedButton>(button).onPressed,isNull);
    await tester.ensureVisible(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(button);await tester.pumpAndSettle();await tester.tap(button);await tester.pumpAndSettle();
    expect(calls.last.method,'allowBusinessDraftPractice');expect(calls.last.arguments,{'businessId':id,'revision':2});
    expect(find.textContaining('No production reliability score'),findsOneWidget);
    expect(find.text('Counts can change if records arrive late.'),findsOneWidget);
    expect(calls.any((c)=>c.method=='generateBusinessMarketingDraft'),isFalse);
  });
  testWidgets('stop is available while approval response is pending and stale approval is ignored',(tester) async {
    final pending=Completer<String>();var revoked=false;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='businessDraftPracticeStatus')return jsonEncode(status(false));
      if(call.method=='allowBusinessDraftPractice')return pending.future;
      if(call.method=='revokeBusinessDraftPractice') { revoked=true;return '{"revoked":true}'; }
      throw StateError('Unexpected method');
    });
    await open(tester);
    await tester.ensureVisible(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Confirm practice recording with screen lock'));await tester.pumpAndSettle();
    await tester.tap(find.text('Confirm practice recording with screen lock'));await tester.pump();
    await tester.ensureVisible(find.text('Stop future practice recording'));await tester.pumpAndSettle();
    await tester.tap(find.text('Stop future practice recording'));await tester.pumpAndSettle();
    expect(revoked,isTrue);
    pending.complete(jsonEncode(status(true)));await tester.pumpAndSettle();
    expect(find.text('Local practice recording is on.'),findsNothing);
    expect(find.textContaining('Recording is off.'),findsOneWidget);
  });
}
