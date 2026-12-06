import 'dart:async';
import 'package:flutter/services.dart';

String friendlyError(
  Object error, {
  String fallback = 'Something went wrong. Try again.',
}) {
  if (error is TimeoutException)
    return 'That took a little too long. Try again.';
  if (error is! PlatformException) return fallback;
  final message = (error.message ?? '').toLowerCase();
  if (message.contains('terminal') ||
      message.contains('shop verification') ||
      message.contains('signed shop')) {
    return 'Open Terminal to your shop, then try again.';
  }
  if (message.contains('ended') || message.contains('window expired'))
    return 'This boost has ended. Create a new one.';
  if (message.contains('daily') && message.contains('cap'))
    return 'Try fewer ads. Today’s TikTok limit is nearly reached.';
  if (message.contains('interval') ||
      message.contains('posting limits') ||
      message.contains('longer')) {
    return 'Give this boost more time, or choose fewer ads.';
  }
  if (message.contains('account') || message.contains('paired device'))
    return 'Check the selected account in Settings.';
  if (message.contains('network') ||
      message.contains('internet') ||
      message.contains('timeout') ||
      message.contains('http')) {
    return 'Check your connection, then try again.';
  }
  if (message.contains('photo') ||
      message.contains('image') ||
      message.contains('eligible') ||
      message.contains('listing')) {
    return 'This item needs a fresh photo or catalogue update.';
  }
  if (message.contains('headline') ||
      message.contains('variation') ||
      message.contains('creative')) {
    return 'We couldn’t prepare this item’s ad. Refresh the catalogue and try again.';
  }
  if (message.contains('amara on') || message.contains('owner'))
    return 'Turn Amara on to continue.';
  if (message.contains('permission') || message.contains('paused'))
    return 'Check this destination in Settings.';
  if (message.contains('discount') ||
      message.contains('widget') ||
      message.contains('name'))
    return 'Check the details and try again.';
  return fallback;
}
