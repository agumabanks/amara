import 'dart:async';
import 'package:flutter/services.dart';

String friendlyError(
  Object error, {
  String fallback = 'Something went wrong. Try again.',
}) {
  if (error is TimeoutException)
    return 'That took a little too long. Try again.';
  if (error is! PlatformException) return fallback;
  if (error.code == 'STUDIO_OFFER_CHANGED')
    return 'This offering changed. Generate a fresh preview to compare the same offer.';
  final message = (error.message ?? '').toLowerCase();
  if (message.contains('boost plan changed'))
    return 'The plan changed. Review the destinations again before starting.';
  if (message.contains('more than 100 destinations'))
    return 'More than 100 destinations are ready. Review channel settings before starting.';
  if (message.contains('choose at least one approved posting destination'))
    return 'No destination selected. Check your channels before starting.';
  if (message.contains('offering changed'))
    return 'This offering changed. Generate a fresh preview to compare the same offer.';
  if (message.contains('shop changed'))
    return 'Shop changed. Refresh before saving again.';
  if (message.contains('settings changed'))
    return 'Settings changed. Refresh before saving again.';
  if (error.code == 'PROMOTE_SCOPE' ||
      message.contains('terminal') ||
      message.contains('shop verification') ||
      message.contains('signed shop')) {
    return 'Open Terminal to your shop, then try again.';
  }
  if (message.contains('charge this phone to at least 16%'))
    return 'Charge this phone to at least 16% before starting or resuming a boost.';
  if (message.contains('posting windows have passed'))
    return 'All remaining posting windows have passed. Create a new boost.';
  if (message.contains('ended') || message.contains('window expired'))
    return 'This boost has ended. Create a new one.';
  if (message.contains('prepare and verify'))
    return 'Give Amara more time per ad. Extend the boost or choose fewer ads.';
  if (message.contains('quiet hours'))
    return 'This boost overlaps quiet hours. Shorten it or change posting hours in Settings.';
  if (message.contains('ad is finishing'))
    return 'An ad is finishing. Wait for its result, then start this boost.';
  if (message.contains('another boost'))
    return 'Another boost uses this account. Choose a later start.';
  if (message.contains('another shop') ||
      message.contains('new boost for the current shop'))
    return 'Create a new boost for this shop.';
  if (message.contains('daily') &&
      (message.contains('cap') || message.contains('limit')))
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
