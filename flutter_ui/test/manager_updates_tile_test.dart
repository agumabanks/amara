import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/manager_updates_tile.dart';

void main() {
  testWidgets('unavailable loading and unchecked updates never masquerade as empty', (tester) async {
    for(final tile in [const ManagerUpdatesTile(unavailable:true),const ManagerUpdatesTile(loading:true),const ManagerUpdatesTile(),const ManagerUpdatesTile(updates:[],unavailable:true)]) {
      await tester.pumpWidget(MaterialApp(home:Scaffold(body:tile)));
      expect(find.text('0 saved updates'),findsNothing);
      await tester.tap(find.text('Saved manager updates'));await tester.pumpAndSettle();
      expect(find.text('No saved updates.'),findsNothing);
      expect(find.textContaining('does not mean there are no pending cases'),findsOneWidget);
      await tester.tap(find.text('Close'));await tester.pumpAndSettle();
    }
  });
  testWidgets('only a successfully loaded empty result displays zero', (tester) async {
    await tester.pumpWidget(const MaterialApp(home:Scaffold(body:ManagerUpdatesTile(updates:[]))));
    expect(find.text('0 saved updates'),findsOneWidget);
    await tester.tap(find.text('Saved manager updates'));await tester.pumpAndSettle();
    expect(find.text('No saved updates.'),findsOneWidget);
  });
  testWidgets('pending unverified cases stay readable without a retry control', (tester) async {
    await tester.pumpWidget(const MaterialApp(home:Scaffold(body:ManagerUpdatesTile(updates:['ASK-EXAMPLE: delivery unresolved. No automatic retry.']))));
    await tester.tap(find.text('Saved manager updates'));await tester.pumpAndSettle();
    expect(find.textContaining('delivery unresolved'),findsOneWidget);
    expect(find.widgetWithText(TextButton,'Retry'),findsNothing);
  });
}
