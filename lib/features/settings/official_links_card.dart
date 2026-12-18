import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/services/native_bridge.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';

/// Installed app version from Android (e.g. `1.0.37 (39)`).
final installedVersionProvider = FutureProvider<String?>(
  (ref) => ref.read(nativeBridgeProvider).getAppVersion(),
);

/// Text shared by "Share app": the official download page.
const String shareAppText =
    'ShyBlack Smart Ride Accepter: ride offer detection and fare filtering '
    'for Android drivers. Download: ${NativeBridge.downloadPageUrl}';

/// Settings → About: official website, download, privacy, support, share
/// and the installed version. Links open in the external browser.
class OfficialLinksCard extends ConsumerWidget {
  const OfficialLinksCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final version = ref.watch(installedVersionProvider).value;

    Future<void> open(String url) async {
      final opened = await ref.read(nativeBridgeProvider).openOfficialLink(url);
      if (!opened && context.mounted) {
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(SnackBar(content: Text('Could not open $url')));
      }
    }

    return ShyCard(
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          _LinkTile(
            key: const Key('link-website'),
            icon: Icons.public_rounded,
            title: 'Official website',
            subtitle: NativeBridge.websiteUrl,
            onTap: () => open(NativeBridge.websiteUrl),
          ),
          const Divider(height: 1, color: AppColors.border),
          _LinkTile(
            key: const Key('link-download'),
            icon: Icons.system_update_rounded,
            title: 'Download latest version',
            subtitle: version == null
                ? 'Get the newest APK from the website'
                : 'Installed: v$version · check the website for a newer APK',
            onTap: () => open(NativeBridge.downloadPageUrl),
          ),
          const Divider(height: 1, color: AppColors.border),
          _LinkTile(
            key: const Key('link-privacy'),
            icon: Icons.privacy_tip_outlined,
            title: 'Privacy policy',
            subtitle: 'What ShyBlack reads, stores and sends',
            onTap: () => open(NativeBridge.privacyPolicyUrl),
          ),
          const Divider(height: 1, color: AppColors.border),
          _LinkTile(
            key: const Key('link-support'),
            icon: Icons.support_agent_rounded,
            title: 'Help & support',
            subtitle: 'Email and the official Telegram channel',
            onTap: () => open(NativeBridge.supportUrl),
          ),
          const Divider(height: 1, color: AppColors.border),
          _LinkTile(
            key: const Key('link-share'),
            icon: Icons.share_rounded,
            title: 'Share app',
            subtitle: 'Send the official download link',
            onTap: () => ref
                .read(nativeBridgeProvider)
                .shareText(text: shareAppText, subject: 'ShyBlack'),
          ),
          const Divider(height: 1, color: AppColors.border),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            child: Row(
              children: [
                const Icon(
                  Icons.info_outline_rounded,
                  size: 20,
                  color: AppColors.textSecondary,
                ),
                const SizedBox(width: 14),
                const Expanded(
                  child: Text(
                    'Installed version',
                    style: TextStyle(
                      fontSize: 12.5,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
                Text(
                  version == null ? '—' : 'v$version',
                  key: const Key('installed-version'),
                  style: const TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: AppColors.neon,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _LinkTile extends StatelessWidget {
  const _LinkTile({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
        child: Row(
          children: [
            Icon(icon, size: 20, color: AppColors.neon),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(
                      fontSize: 12.5,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    subtitle,
                    style: const TextStyle(
                      fontSize: 10,
                      color: AppColors.textMuted,
                      height: 1.3,
                    ),
                  ),
                ],
              ),
            ),
            const Icon(
              Icons.open_in_new_rounded,
              size: 17,
              color: AppColors.textMuted,
            ),
          ],
        ),
      ),
    );
  }
}
