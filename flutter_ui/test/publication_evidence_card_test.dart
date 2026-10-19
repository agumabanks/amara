import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import '../lib/screens/settings/publication_evidence_card.dart';

void main() {
  testWidgets('Unavailable reporting never displays zero as a result', (
    tester,
  ) async {
    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: PublicationEvidenceCard(evidence: {'available': false}),
        ),
      ),
    );
    expect(find.textContaining('outcomes remain unresolved'), findsOneWidget);
    expect(find.textContaining('Verified at send: 0'), findsNothing);
  });
  testWidgets(
    'Original and later proof stay separate from unknown and failed',
    (tester) async {
      await tester.pumpWidget(
        const MaterialApp(
          home: Scaffold(
            body: PublicationEvidenceCard(
              evidence: {
                'verifiedAtSend': 3,
                'verifiedByReconciliation': 2,
                'unconfirmed': 7,
                'failedAsRecorded': 4,
                'historicalUnconfirmed': 5,
                'newUnconfirmed': 2,
                'newAgedUnconfirmed': 1,
                'cancelled': 1,
              },
            ),
          ),
        ),
      );
      expect(find.textContaining('Verified at send: 3'), findsOneWidget);
      expect(
        find.textContaining('Verified later: 2 (public metadata)'),
        findsOneWidget,
      );
      expect(find.textContaining('Still unconfirmed: 7'), findsOneWidget);
      expect(find.textContaining('Failed as recorded: 4'), findsOneWidget);
      expect(
        find.textContaining('Failed does not always mean unpublished'),
        findsOneWidget,
      );
    },
  );
}
