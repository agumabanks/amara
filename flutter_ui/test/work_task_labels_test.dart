import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/work/task_labels.dart';

void main() {
  test('read-only work is labelled as a check rather than a publication', () {
    expect(
      taskLabel('WA_BROADCAST', payload: {'recovery_check': true}),
      'Group schedule check',
    );
    expect(
      taskLabel('WA_BROADCAST', workKey: 'wa-group-recovery:123:example'),
      'Group schedule check',
    );
    expect(
      taskLabel('WA_BROADCAST', payload: '{"read_only":true}'),
      'Group schedule check',
    );
    expect(taskLabel('TIKTOK_COMMENT_REPLY'), 'TikTok community check');
    expect(
      taskLabel('TIKTOK_COMMENT_REPLY', payload: {'notification_id': 'notice'}),
      'TikTok comment reply',
    );
    expect(taskLabel('tiktok_public_comment'), 'TikTok comment');
    expect(
      taskLabel('TIKTOK_POST_PUBLISH', payload: {'prepare_only': true}),
      'Prepare TikTok ad',
    );
  });
}
