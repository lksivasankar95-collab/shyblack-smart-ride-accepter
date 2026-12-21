import 'package:flutter/material.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'user_guide_content.dart';

/// In-app user guide: every option, what it does and when to use it.
/// Read-only and offline; the text lives in [userGuide].
class UserGuidePage extends StatefulWidget {
  const UserGuidePage({super.key});

  @override
  State<UserGuidePage> createState() => _UserGuidePageState();
}

class _UserGuidePageState extends State<UserGuidePage> {
  String _query = '';

  @override
  Widget build(BuildContext context) {
    final searching = _query.trim().isNotEmpty;
    final sections = <(GuideSection, List<GuideEntry>)>[
      for (final section in userGuide)
        (section, section.entries.where((e) => e.matches(_query)).toList()),
    ].where((s) => s.$2.isNotEmpty).toList();

    return Scaffold(
      appBar: AppBar(title: const Text('User guide')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 40),
          children: [
            const ScreenTitle(
              title: 'How to use ShyBlack',
              subtitle:
                  'Every option explained: what it does and when to use it. '
                  'New driver? Start with the first section.',
            ),
            const SizedBox(height: 16),
            TextField(
              key: const Key('user-guide-search'),
              onChanged: (value) => setState(() => _query = value),
              decoration: const InputDecoration(
                prefixIcon: Icon(Icons.search_rounded),
                hintText: 'Search, e.g. pickup, accessibility, Result unknown',
              ),
            ),
            const SizedBox(height: 16),
            if (sections.isEmpty)
              const EmptyState(
                icon: Icons.search_off_rounded,
                title: 'Nothing found',
                message: 'Try another word, such as fare, pickup or battery.',
              ),
            for (final (section, entries) in sections) ...[
              ShyCard(
                padding: EdgeInsets.zero,
                child: Theme(
                  data: Theme.of(
                    context,
                  ).copyWith(dividerColor: Colors.transparent),
                  child: ExpansionTile(
                    // A new key per search so matching sections open.
                    key: PageStorageKey('${section.title}|$searching'),
                    initiallyExpanded:
                        searching || identical(section, userGuide.first),
                    title: Text(
                      section.title,
                      style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    subtitle: Text(
                      section.intro,
                      style: const TextStyle(
                        fontSize: 11,
                        color: AppColors.textMuted,
                        height: 1.35,
                      ),
                    ),
                    childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
                    children: [for (final e in entries) _EntryView(entry: e)],
                  ),
                ),
              ),
              const SizedBox(height: 12),
            ],
          ],
        ),
      ),
    );
  }
}

class _EntryView extends StatelessWidget {
  const _EntryView({required this.entry});

  final GuideEntry entry;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            entry.title,
            style: const TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w700,
              color: AppColors.neon,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            entry.what,
            style: const TextStyle(
              fontSize: 12,
              height: 1.45,
              color: AppColors.textPrimary,
            ),
          ),
          if (entry.when != null) ...[
            const SizedBox(height: 4),
            Text(
              entry.when!,
              style: const TextStyle(
                fontSize: 12,
                height: 1.45,
                color: AppColors.textSecondary,
              ),
            ),
          ],
          if (entry.where != null) ...[
            const SizedBox(height: 4),
            Text(
              'Where: ${entry.where}',
              style: const TextStyle(
                fontSize: 11,
                fontStyle: FontStyle.italic,
                color: AppColors.textMuted,
              ),
            ),
          ],
        ],
      ),
    );
  }
}
