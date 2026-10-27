import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/business_marketing_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  const id='00000000-0000-4000-8000-000000000001';
  const screen=BusinessMarketingScreen(businessId:id,revision:2,businessName:'Village Repairs');
  Map<String,dynamic> status(bool enabled)=>{'status':'PUBLIC_MARKETING_DRAFTS_ONLY','consentEnabled':enabled,'processor':'api.groq.com','model':'synthetic-model'};
  Map<String,dynamic> draft()=>{'status':'UNREVIEWED_DRAFT','business_id':id,'profile_revision':2,'external_actions_authorized':false,
    'title':'Repair enquiries','body':'Ask about bicycle repairs.','source_fields':['offerings'],'uncertainties':['Availability needs review']};
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  testWidgets('screen appears before consent storage and generation defaults disabled',(tester) async {
    final pending=Completer<String>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call)=>call.method=='businessMarketingDraftHistory' ? Future.value('{"drafts":[]}') : pending.future);
    await tester.pumpWidget(const MaterialApp(home:screen));
    expect(find.text('Marketing drafts'),findsOneWidget);
    expect(find.textContaining('Checking current public facts'),findsOneWidget);
    await tester.scrollUntilVisible(find.text('Generate draft with Groq'),200);
    expect(tester.widget<FilledButton>(find.widgetWithText(FilledButton,'Generate draft with Groq')).onPressed,isNull);
    pending.complete(jsonEncode(status(false)));await tester.pumpAndSettle();
    expect(find.text('Confirm consent with screen lock'),findsOneWidget);
  });
  testWidgets('explicit consent calls native owner confirmation and returns unreviewed draft only',(tester) async {
    final calls=<MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='businessMarketingDraftHistory')return '{"drafts":[]}';
      calls.add(call);
      if(call.method=='businessMarketingStatus')return jsonEncode(status(false));
      if(call.method=='allowBusinessMarketingDrafts')return jsonEncode(status(true));
      if(call.method=='generateBusinessMarketingDraft')return jsonEncode(draft());
      throw StateError('Unexpected method');
    });
    await tester.pumpWidget(const MaterialApp(home:screen));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Confirm consent with screen lock'),200);
    expect(tester.widget<OutlinedButton>(find.widgetWithText(OutlinedButton,'Confirm consent with screen lock')).onPressed,isNull);
    await tester.ensureVisible(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Confirm consent with screen lock'));await tester.pumpAndSettle();
    await tester.tap(find.text('Confirm consent with screen lock'));await tester.pumpAndSettle();
    expect(calls.firstWhere((c)=>c.method=='allowBusinessMarketingDrafts').arguments,{'businessId':id,'revision':2,'validDays':7});
    await tester.ensureVisible(find.text('Generate draft with Groq'));await tester.pumpAndSettle();
    await tester.tap(find.text('Generate draft with Groq'));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Repair enquiries'),200);
    expect(find.textContaining('UNREVIEWED DRAFT'),findsOneWidget);
    expect(find.text('Ask about bicycle repairs.'),findsOneWidget);
    expect(calls.firstWhere((c)=>c.method=='generateBusinessMarketingDraft').arguments,
      {'businessId':id,'revision':2,'channel':'LINKEDIN','language':'ENGLISH'});
    expect(calls.any((c)=>c.method.contains('ublish') || c.method.contains('send')),isFalse);
  });
  testWidgets('revoke stays available during request and late draft cannot appear',(tester) async {
    final pending=Completer<String>();var enabled=true;var revoked=false;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='businessMarketingDraftHistory')return '{"drafts":[]}';
      if(call.method=='businessMarketingStatus')return jsonEncode(status(enabled));
      if(call.method=='generateBusinessMarketingDraft')return pending.future;
      if(call.method=='revokeBusinessMarketingDrafts') { enabled=false;revoked=true;return '{"revoked":true}'; }
      throw StateError('Unexpected method');
    });
    await tester.pumpWidget(const MaterialApp(home:screen));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Generate draft with Groq'),250);
    await tester.tap(find.text('Generate draft with Groq'));await tester.pump();
    await tester.ensureVisible(find.text('Stop future model draft requests'));await tester.pump();
    await tester.tap(find.text('Stop future model draft requests'));await tester.pumpAndSettle();
    expect(revoked,isTrue);
    pending.complete(jsonEncode(draft()));await tester.pumpAndSettle();
    expect(find.text('Ask about bicycle repairs.'),findsNothing);
    await tester.scrollUntilVisible(find.text('Generate draft with Groq'),200);await tester.pumpAndSettle();
    expect(tester.widget<FilledButton>(find.widgetWithText(FilledButton,'Generate draft with Groq')).onPressed,isNull);
  });
  testWidgets('wrong business result is rejected without showing its text',(tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='businessMarketingDraftHistory')return '{"drafts":[]}';
      if(call.method=='businessMarketingStatus')return jsonEncode(status(true));
      return jsonEncode({...draft(),'business_id':'wrong-business','body':'OTHER BUSINESS COPY'});
    });
    await tester.pumpWidget(const MaterialApp(home:screen));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Generate draft with Groq'),250);
    await tester.tap(find.text('Generate draft with Groq'));await tester.pumpAndSettle();
    expect(find.text('OTHER BUSINESS COPY'),findsNothing);
    expect(find.textContaining('Draft could not be verified and saved'),findsOneWidget);
  });
}
