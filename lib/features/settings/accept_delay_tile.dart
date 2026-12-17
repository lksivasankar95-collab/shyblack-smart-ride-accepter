import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/services/native_bridge.dart';
import '../../core/theme/app_colors.dart';

/// Owner request 2026-12-17: with automatic acceptance ON, wait a typed
/// 0–1000 ms before the accept tap. Stored natively; every safety gate still
/// runs at tap time, after the wait.
class AcceptDelayTile extends ConsumerStatefulWidget {
  const AcceptDelayTile({super.key});

  @override
  ConsumerState<AcceptDelayTile> createState() => _AcceptDelayTileState();
}

class _AcceptDelayTileState extends ConsumerState<AcceptDelayTile> {
  final _controller = TextEditingController();
  int? _stored;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final ms = await ref.read(nativeBridgeProvider).getAcceptDelayMs();
    if (!mounted) return;
    setState(() {
      _stored = ms;
      _controller.text = '$ms';
    });
  }

  Future<void> _save() async {
    final value = int.tryParse(_controller.text.trim());
    if (value == null ||
        value < NativeBridge.acceptDelayMinMs ||
        value > NativeBridge.acceptDelayMaxMs) {
      setState(() => _error = 'Enter 0 to 1000 ms');
      return;
    }
    try {
      final stored = await ref
          .read(nativeBridgeProvider)
          .setAcceptDelayMs(value);
      if (!mounted) return;
      setState(() {
        _stored = stored;
        _error = null;
        _controller.text = '$stored';
      });
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text('Accept delay saved: $stored ms')));
    } on NativeBridgeException catch (error) {
      if (!mounted) return;
      setState(() => _error = 'Not saved: ${error.message ?? 'error'}');
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final stored = _stored;
    return Padding(
      padding: const EdgeInsets.fromLTRB(62, 4, 16, 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Accept delay', style: Theme.of(context).textTheme.titleSmall),
          const SizedBox(height: 2),
          Text(
            stored == null
                ? 'Loading…'
                : stored == 0
                ? 'Taps Accept immediately (0 ms)'
                : 'Waits $stored ms, then taps Accept',
            style: const TextStyle(color: AppColors.textSecondary),
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: TextField(
                  key: const Key('accept-delay-ms'),
                  controller: _controller,
                  keyboardType: TextInputType.number,
                  inputFormatters: [
                    FilteringTextInputFormatter.digitsOnly,
                    LengthLimitingTextInputFormatter(4),
                  ],
                  decoration: InputDecoration(
                    labelText: 'Delay (0–1000 ms)',
                    suffixText: 'ms',
                    errorText: _error,
                    isDense: true,
                  ),
                  onSubmitted: (_) => _save(),
                ),
              ),
              const SizedBox(width: 10),
              FilledButton(
                key: const Key('accept-delay-save'),
                onPressed: _save,
                child: const Text('SAVE'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
