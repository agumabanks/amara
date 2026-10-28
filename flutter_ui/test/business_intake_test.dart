import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/business_intake_preview.dart';
import 'package:sanaa_agent_ui/screens/settings/business_setup_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  Map<String,dynamic> preview()=>{'business_id':'a','profile_revision':2,'mode':'LOCAL_PREVIEW_ONLY','external_actions_authorized':false,'qualification_verified':false,'questions':[{'field':'dates','question':'Which dates?'}]};
  testWidgets('preview loads only on request and never invokes a send', (tester) async {
    final calls=<String>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      calls.add(call.method);expect(call.method,'businessIntakePreview');
      expect(call.arguments,{'businessId':'a','revision':2});return jsonEncode(preview());
    });
    await tester.pumpWidget(const MaterialApp(home:Scaffold(body:BusinessIntakePreview(businessId:'a',revision:2))));
    expect(calls,isEmpty);
    await tester.tap(find.text('Preview intake questions'));await tester.pumpAndSettle();
    expect(find.text('Which dates?'),findsOneWidget);
    expect(find.textContaining('No message sent'),findsOneWidget);
    expect(find.textContaining('not a qualified lead'),findsOneWidget);
    expect(calls,['businessIntakePreview']);
  });
  testWidgets('wrong scope and read failure never show a valid preview', (tester) async {
    var fail=false;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(fail)throw PlatformException(code:'MISSING');
      return jsonEncode({...preview(),'business_id':'other'});
    });
    await tester.pumpWidget(const MaterialApp(home:Scaffold(body:BusinessIntakePreview(businessId:'a',revision:2))));
    await tester.tap(find.text('Preview intake questions'));await tester.pumpAndSettle();
    expect(find.text('Which dates?'),findsNothing);expect(find.textContaining('unavailable'),findsOneWidget);
    fail=true;await tester.tap(find.text('Preview intake questions'));await tester.pumpAndSettle();
    expect(find.textContaining('unavailable'),findsOneWidget);
  });
  testWidgets('business editor saves only owner selected intake fields', (tester) async {
    Map? saved;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      expect(call.method,'saveBusinessProfile');
      saved=jsonDecode((call.arguments as Map)['profile'] as String) as Map;
      return jsonEncode({...saved!,'revision':2});
    });
    await tester.pumpWidget(const MaterialApp(home:BusinessProfileEditor(profile:{'business_id':'a','revision':1,'public_name':'Repair workshop','category':'Repairs','timezone':'Africa/Kampala','currency':'UGX'})));
    await tester.scrollUntilVisible(find.text('Dates'),500,scrollable:find.byType(Scrollable).first);await tester.pumpAndSettle();await tester.tap(find.text('Dates'));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Save business draft'),300,scrollable:find.byType(Scrollable).first);await tester.pumpAndSettle();await tester.tap(find.text('Save business draft'));await tester.pumpAndSettle();
    expect(saved?['intake'],{'version':1,'fields':['dates']});
  });
}
