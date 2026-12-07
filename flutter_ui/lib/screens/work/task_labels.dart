import 'dart:convert';

const _labels = {
  'wa_followup': 'WhatsApp follow-up',
  'wa_reply_inbound': 'WhatsApp reply',
  'wa_broadcast': 'WhatsApp group promotion',
  'wa_meeting_reminder': 'WhatsApp meeting reminder',
  'broadcast_group_whatsapp': 'WhatsApp group promotion',
  'follow_up_whatsapp': 'WhatsApp follow-up',
  'send_whatsapp_attachment': 'WhatsApp attachment',
  'post_whatsapp_status': 'WhatsApp Status',
  'post_whatsapp_media_status': 'WhatsApp media Status',
  'post_instagram': 'Instagram post',
  'instagram_publish': 'Instagram post',
  'youtube_short_publish': 'YouTube Short',
  'tiktok_post_publish': 'TikTok video',
  'tiktok_story_publish': 'TikTok story',
  'tiktok_analytics_check': 'TikTok analytics check',
  'tiktok_comment_reply': 'TikTok community check',
  'tiktok_public_comment': 'TikTok comment',
  'soko_audit': 'Soko shop review',
  'soko_order_confirm': 'Soko order confirmation',
  'soko_restock_draft': 'Soko restock draft',
  'soko_price_adjust': 'Soko price adjustment',
  'soko_inventory_check': 'Soko inventory check',
  'jiji_scrape': 'Jiji market research',
  'jumia_capture': 'Jumia market research',
  'market_analysis': 'Market analysis',
  'internal_reconciliation': 'Delivery review',
  'internal_commercial_cycle': 'Business activity review',
  'internal_briefing_prep': 'Manager briefing',
  'internal_ledger_compaction': 'Record maintenance',
  'internal_health_check': 'Device health check',
  'internal_config_sync': 'Settings sync',
  'owner_scheduled_command': 'Scheduled owner task',
  'reply_whatsapp': 'WhatsApp reply',
  'send_whatsapp': 'WhatsApp message',
  'notify_owner_whatsapp': 'Message to your manager',
  'post_youtube_short': 'YouTube Short',
  'post_tiktok': 'TikTok video',
  'post_tiktok_story': 'TikTok story',
};

String? taskLabel(Object? kind, {Object? payload, Object? workKey}) {
  final key = kind?.toString().toLowerCase();
  Map data = const {};
  if (payload is Map) {
    data = payload;
  } else if (payload is String) {
    try {
      final decoded = jsonDecode(payload);
      if (decoded is Map) data = decoded;
    } catch (_) {}
  }
  if (key == 'wa_broadcast') {
    if (data['read_only'] == true ||
        data['recovery_check'] == true ||
        data['schedule_reassessment'] == true ||
        workKey?.toString().startsWith('wa-group-recovery:') == true ||
        workKey?.toString().startsWith('wa-group-schedule-review:') == true)
      return 'Group schedule check';
    if (data['status_media'] == true) return 'WhatsApp Status';
  }
  if (key == 'tiktok_comment_reply' &&
      '${data['notification_id'] ?? ''}'.isNotEmpty)
    return 'TikTok comment reply';
  if (key == 'tiktok_post_publish' && data['prepare_only'] == true)
    return 'Prepare TikTok ad';
  return _labels[key];
}
