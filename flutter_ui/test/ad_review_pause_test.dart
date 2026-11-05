import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets('artwork review pause is visible and changes only ad publication in both directions', (tester) async {
    const channel=MethodChannel('com.sanaa.agent/core');
    var paused=true;
    final writes=<MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='amaraSettings') return {'adPublishingHold':paused,'whatsAppInboundEnabled':true,'whatsAppFollowUpsEnabled':true};
      if(call.method=='setAmaraSetting') {
        writes.add(call);paused=(call.arguments as Map)['value'] as bool;
      }
      return true;
    });
    await tester.pumpWidget(const MaterialApp(home:SettingsScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(ChoiceChip, 'Publishing'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Ad Studio 360'),250);
    await Scrollable.ensureVisible(tester.element(find.text('Ad Studio 360')), alignment: 0.4);
    expect(find.text('Paused for artwork review'),findsOneWidget);
    await tester.tap(find.text('Ad Studio 360'));await tester.pumpAndSettle();
    expect(find.byTooltip('Refresh studio'), findsOneWidget);
    await tester.pageBack();await tester.pumpAndSettle();
    final panel = find.ancestor(of:find.text('Ad Studio 360'),matching:find.byType(ExpansionTile));
    await tester.tap(find.descendant(of:panel,matching:find.byIcon(Icons.expand_more)));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Pause ad publishing'));
    final row=find.ancestor(of:find.text('Pause ad publishing'),matching:find.byType(Row)).first;
    final toggle=find.descendant(of:row,matching:find.byType(Switch));
    await tester.tap(toggle);await tester.pumpAndSettle();
    expect(writes.single.arguments,{'key':'adPublishingHold','value':false});
    await tester.tap(toggle);await tester.pumpAndSettle();
    expect(writes.last.arguments,{'key':'adPublishingHold','value':true});
    expect(writes.length,2);
    expect(find.textContaining('Customer replies and lead follow-ups stay available'),findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null);
  });
}
