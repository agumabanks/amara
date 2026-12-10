import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'screens/home/home_screen.dart';
import 'screens/work/work_screen.dart';
import 'screens/market/market_screen.dart';
import 'screens/promote/promote_screen.dart';
import 'screens/settings/settings_screen.dart';
import 'screens/chat/chat_tab.dart';
import 'screens/onboarding/onboarding_screen.dart';
import 'bridge/agent_channel.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const SanaaAgentApp());
}

class SanaaAgentApp extends StatelessWidget {
  const SanaaAgentApp({super.key});

  static const _canvas = Color(0xFF050606);
  static const _surface = Color(0xFF111313);
  static const _accent = Color(0xFF65E6C4);

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'Sanaa Agent',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      brightness: Brightness.dark,
      scaffoldBackgroundColor: _canvas,
      useMaterial3: true,
      textTheme: GoogleFonts.outfitTextTheme(ThemeData.dark().textTheme),
      colorScheme: const ColorScheme.dark(
        primary: _accent,
        onPrimary: Color(0xFF002019),
        secondary: Color(0xFFA7B5FF),
        tertiary: Color(0xFFFFC68A),
        surface: _surface,
        onSurface: Color(0xFFF4F7F6),
        error: Color(0xFFFFB4AB),
      ),
      dividerColor: Colors.white.withValues(alpha: .08),
      splashFactory: InkSparkle.splashFactory,
      cardTheme: CardThemeData(
        color: _surface,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(22),
          side: BorderSide(color: Colors.white.withValues(alpha: .07)),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size(48, 48),
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(16),
          ),
          textStyle: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      iconButtonTheme: IconButtonThemeData(
        style: IconButton.styleFrom(
          backgroundColor: Colors.white.withValues(alpha: .055),
          foregroundColor: const Color(0xFFDCE4E2),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: const Color(0xFF151818),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(16),
          borderSide: BorderSide.none,
        ),
      ),
    ),
    home: const _RootScreen(),
  );
}

class _RootScreen extends StatefulWidget {
  const _RootScreen();

  @override
  State<_RootScreen> createState() => _RootScreenState();
}

class _RootScreenState extends State<_RootScreen> {
  late final _setup = AgentChannel.setupComplete().onError((_, __) => false);

  @override
  Widget build(BuildContext context) => FutureBuilder<bool>(
    future: _setup,
    builder: (_, snapshot) {
      if (!snapshot.hasData) {
        return const Scaffold(
          body: Center(
            child: Text(
              'Amara',
              style: TextStyle(fontSize: 32, fontWeight: FontWeight.w700),
            ),
          ),
        );
      }
      return snapshot.data == true
          ? const AppShell()
          : const OnboardingScreen();
    },
  );
}

class AppShell extends StatefulWidget {
  const AppShell({super.key});

  @override
  State<AppShell> createState() => AppShellState();
}

class AppShellState extends State<AppShell> {
  int _index = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      AgentChannel.amaraSettings(
        includeDetails: false,
      ).catchError((_) => <String, dynamic>{});
    });
  }

  void switchTab(int index) => setState(() => _index = index);

  List<Widget> get _tabs => [
    HomeScreen(active: _index == 0),
    WorkScreen(active: _index == 1),
    MarketScreen(active: _index == 2),
    PromoteScreen(active: _index == 3),
    ChatTab(),
    SettingsScreen(active: _index == 5),
  ];

  @override
  Widget build(BuildContext context) => Scaffold(
    body: IndexedStack(index: _index, children: _tabs),
    bottomNavigationBar: Container(
      decoration: BoxDecoration(
        color: const Color(0xF20B0D0D),
        border: Border(
          top: BorderSide(color: Colors.white.withValues(alpha: 0.06)),
        ),
      ),
      child: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(8, 7, 8, 8),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceAround,
            children: [
              _navItem(0, Icons.home_outlined, Icons.home, 'Home'),
              _navItem(1, Icons.work_outline, Icons.work, 'Work'),
              _navItem(
                2,
                Icons.trending_up_outlined,
                Icons.trending_up,
                'Market',
              ),
              _navItem(3, Icons.campaign_outlined, Icons.campaign, 'Promote'),
              _navItem(4, Icons.chat_bubble_outline, Icons.chat_bubble, 'Chat'),
              _navItem(5, Icons.settings_outlined, Icons.settings, 'Settings'),
            ],
          ),
        ),
      ),
    ),
  );

  Widget _navItem(int i, IconData icon, IconData activeIcon, String label) {
    final active = _index == i;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => setState(() => _index = i),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 200),
        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 9),
        decoration: BoxDecoration(
          color: active
              ? SanaaAgentApp._accent.withValues(alpha: 0.13)
              : Colors.transparent,
          borderRadius: BorderRadius.circular(18),
          border: active
              ? Border.all(color: SanaaAgentApp._accent.withValues(alpha: .16))
              : null,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              active ? activeIcon : icon,
              color: active ? SanaaAgentApp._accent : Colors.white38,
              size: 20,
            ),
            const SizedBox(height: 4),
            Text(
              label,
              style: TextStyle(
                fontSize: 9,
                fontWeight: active ? FontWeight.w700 : FontWeight.w500,
                color: active ? SanaaAgentApp._accent : Colors.white38,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Global accessor for tab switching from child screens
AppShellState? getAppShellState(BuildContext context) {
  AppShellState? state;
  context.visitAncestorElements((element) {
    if (element is StatefulElement && element.state is AppShellState) {
      state = element.state as AppShellState;
      return false;
    }
    return true;
  });
  return state;
}
