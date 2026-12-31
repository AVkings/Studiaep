import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:superwallkit_flutter/superwallkit_flutter.dart';

/// True only after Superwall finished configuring on this device.
final ValueNotifier<bool> ready = ValueNotifier<bool>(false);

/// Starts Superwall once at app launch. Without a valid public key, it stays off.
void configureSuperwall() {
  if (kIsWeb) return;
  if (defaultTargetPlatform != TargetPlatform.iOS &&
      defaultTargetPlatform != TargetPlatform.android) {
    return;
  }

  const iosKey = String.fromEnvironment('SUPERWALL_IOS_API_KEY');
  const androidKey = String.fromEnvironment('SUPERWALL_ANDROID_API_KEY');
  final key = defaultTargetPlatform == TargetPlatform.iOS
      ? iosKey
      : androidKey;
  if (key.isEmpty || !key.startsWith('pk_')) return;

  final options = SuperwallOptions();
  if (kDebugMode) {
    options.testModeBehavior = TestModeBehavior.always;
  }

  try {
    Superwall.configure(key, options: options, completion: () async {
      try {
        ready.value = await Superwall.shared.getConfigurationStatus() == ConfigurationStatus.configured;
      } catch (_) {}
    });
  } catch (_) {
    ready.value = false;
  }
}

/// Upgrade action that opens the Superwall paywall for `campaign_trigger`.
class SuperwallUpgradeButton extends StatelessWidget {
  const SuperwallUpgradeButton({super.key});

  @override
  Widget build(BuildContext context) => ValueListenableBuilder<bool>(
    valueListenable: ready,
    builder: (context, isReady, _) {
      if (!isReady) return const SizedBox.shrink();
      return FilledButton.icon(
        onPressed: () async {
          try {
            await Superwall.shared.registerPlacement('campaign_trigger');
          } catch (_) {
            // Free access stays available when the paywall cannot be shown.
          }
        },
        icon: const Icon(Icons.workspace_premium_rounded),
        label: const Text('Upgrade'),
        style: FilledButton.styleFrom(
          minimumSize: const Size.fromHeight(50),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(16),
          ),
        ),
      );
    },
  );
}