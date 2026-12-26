import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';
import 'package:google_fonts/google_fonts.dart';
import 'screens/home/home_screen.dart';
import 'screens/work/work_screen.dart';
import 'screens/market/market_screen.dart';
import 'screens/promote/promote_screen.dart';
import 'screens/settings/settings_screen.dart';
import 'screens/chat/chat_screen.dart';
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
      platform: TargetPlatform.iOS,
      appBarTheme: const AppBarTheme(
        backgroundColor: Color(0xFF050606),
        elevation: 0,
        scrolledUnderElevation: 0,
      ),
      listTileTheme: const ListTileThemeData(
        minVerticalPadding: 12,
        subtitleTextStyle: TextStyle(
          color: Color(0xFF98989D),
          fontSize: 13,
          height: 1.35,
        ),
      ),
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
      expansionTileTheme: const ExpansionTileThemeData(
        shape: Border(),
        collapsedShape: Border(),
        childrenPadding: EdgeInsets.only(bottom: 12),
      ),
      splashFactory: InkSparkle.splashFactory,
      cardTheme: CardThemeData(
        color: const Color(0xFF1C1C1E),
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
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
        fillColor: const Color(0xFF2C2C2E),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(16),
          borderSide: BorderSide.none,
        ),
      ),
    ),
    home: const _RootScreen(),
  );
}

class _RootScreen extends StatelessWidget {
  const _RootScreen();

  @override
  Widget build(BuildContext context) => FutureBuilder<bool>(
    future: AgentChannel.setupComplete().onError((_, __) => false),
    builder: (_, snapshot) {
      if (!snapshot.hasData) {
        return const Scaffold(body: Center(child: SizedBox.shrink()));
      }
      return snapshot.data == true
          ? const AppShell()
          : const OnboardingScreen();
    },
  );
}

enum AppTab { home, work, market, promote, chat, settings }

class AppShell extends StatefulWidget {
  const AppShell({super.key});

  @override
  State<AppShell> createState() => AppShellState();
}

class AppShellState extends State<AppShell> {
  int _index = 0;

  final Set<int> _visited = {0};
  void switchTab(int index) {
    if (index < 0 || index > 5) return;
    setState(() {
      _visited.add(index);
      _index = index;
    });
  }

  List<Widget> get _tabs => [
    HomeScreen(active: _index == 0),
    WorkScreen(active: _index == 1),
    MarketScreen(active: _index == 2),
    PromoteScreen(active: _index == 3),
    ChatScreen(active: _index == 4),
    SettingsScreen(active: _index == 5),
  ];

  @override
  Widget build(BuildContext context) => Scaffold(
    body: IndexedStack(
      index: _index,
      children: _tabs
          .asMap()
          .entries
          .map(
            (entry) => _visited.contains(entry.key)
                ? entry.value
                : const SizedBox.shrink(),
          )
          .toList(),
    ),
    bottomNavigationBar: CupertinoTabBar(
      currentIndex: _index,
      onTap: switchTab,
      backgroundColor: const Color(0xEB101012),
      activeColor: SanaaAgentApp._accent,
      inactiveColor: const Color(0xFF8E8E93),
      height: 54,
      iconSize: 23,
      border: const Border(
        top: BorderSide(color: Color(0x332C2C2E), width: .5),
      ),
      items: const [
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.house),
          activeIcon: Icon(CupertinoIcons.house_fill),
          label: 'Home',
        ),
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.briefcase),
          activeIcon: Icon(CupertinoIcons.briefcase_fill),
          label: 'Work',
        ),
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.chart_bar),
          activeIcon: Icon(CupertinoIcons.chart_bar_fill),
          label: 'Market',
        ),
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.speaker_2),
          activeIcon: Icon(CupertinoIcons.speaker_2_fill),
          label: 'Promote',
        ),
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.chat_bubble),
          activeIcon: Icon(CupertinoIcons.chat_bubble_fill),
          label: 'Chat',
        ),
        BottomNavigationBarItem(
          icon: Icon(CupertinoIcons.gear),
          activeIcon: Icon(CupertinoIcons.gear_solid),
          label: 'Settings',
        ),
      ],
    ),
  );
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
