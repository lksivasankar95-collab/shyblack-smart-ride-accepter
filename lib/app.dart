import 'package:flutter/material.dart';

import '../core/theme/app_theme.dart';
import 'features/splash/splash_page.dart';

class ShyBlackApp extends StatelessWidget {
  const ShyBlackApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'ShyBlack Smart Ride Accepter',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.dark,
      themeMode: ThemeMode.dark,
      home: const SplashPage(),
    );
  }
}
