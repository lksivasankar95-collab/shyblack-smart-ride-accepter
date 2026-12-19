import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../core/theme/app_colors.dart';

enum Policy {
  privacy('Privacy Policy', 'docs/legal/PRIVACY_POLICY.md'),
  terms('Terms and Conditions', 'docs/legal/TERMS_AND_CONDITIONS.md'),
  refund(
    'Refund and Cancellation Policy',
    'docs/legal/REFUND_AND_CANCELLATION_POLICY.md',
  ),
  disclaimer(
    'Third-Party Ride Platform Disclaimer',
    'docs/legal/THIRD_PARTY_PLATFORM_DISCLAIMER.md',
  );

  const Policy(this.title, this.asset);
  final String title;
  final String asset;
}

/// Shows a bundled policy document as plain, selectable text.
class PolicyPage extends StatelessWidget {
  const PolicyPage({super.key, required this.policy, this.bundle});

  final Policy policy;
  final AssetBundle? bundle;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(policy.title)),
      body: FutureBuilder<String>(
        future: (bundle ?? rootBundle).loadString(policy.asset),
        builder: (context, snap) {
          if (snap.hasError) {
            return const Center(child: Text('Policy could not be loaded.'));
          }
          if (!snap.hasData) {
            return const Center(
              child: CircularProgressIndicator(color: AppColors.neon),
            );
          }
          return SingleChildScrollView(
            padding: const EdgeInsets.all(18),
            child: SelectableText(
              // Plain-text rendering of the Markdown source.
              snap.data!.replaceAll(RegExp(r'^#+\s*', multiLine: true), ''),
              style: const TextStyle(
                color: AppColors.textPrimary,
                height: 1.45,
                fontSize: 14,
              ),
            ),
          );
        },
      ),
    );
  }
}
