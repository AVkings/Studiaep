import 'dart:async';

import 'package:app_links/app_links.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:url_launcher/url_launcher.dart';

import 'data/app_api.dart';
import 'data/models.dart';
import 'data/session_store.dart';
import 'superwall_setup.dart';

const _canvas = Color(0xFFF6F5F0);
const _paper = Color(0xFFFFFEFB);
const _ink = Color(0xFF20231F);
const _muted = Color(0xFF777D75);
const _green = Color(0xFF315D4A);
const _greenSoft = Color(0xFFE7EEE7);
const _orange = Color(0xFFCB6D4B);
const _line = Color(0xFFE7E6DF);

class StudiKitEZApp extends StatefulWidget {
  const StudiKitEZApp({super.key});

  @override
  State<StudiKitEZApp> createState() => _StudiKitEZAppState();
}

class _StudiKitEZAppState extends State<StudiKitEZApp> {
  final _sessions = const SessionStore();
  final _links = AppLinks();
  final _messengerKey = GlobalKey<ScaffoldMessengerState>();
  late final AppApi _api = AppApi(_sessions);
  StreamSubscription<Uri>? _linkSubscription;
  AppSession? _session;
  bool _ready = false;
  bool _handlingLink = false;
  final Set<String> _handledLinks = {};

  @override
  void initState() {
    super.initState();
    _listenForLinks();
    unawaited(_bootstrap());
  }

  void _listenForLinks() {
    _linkSubscription = _links.uriLinkStream.listen(
      (uri) => unawaited(_completeGoogleLogin(uri)),
      onError: (Object error) {
        _showError('Could not open the sign-in link. Please try again.');
      },
    );
  }

  Future<void> _bootstrap() async {
    final savedSession = await _sessions.readSession();
    Uri? initialLink;
    try {
      initialLink = await _links.getInitialLink();
    } on MissingPluginException {
      initialLink = null;
    }
    if (initialLink != null) {
      await _completeGoogleLogin(initialLink, showError: false);
    }
    await Future<void>.delayed(const Duration(milliseconds: 1500));
    if (!mounted) return;
    setState(() {
      _session ??= savedSession;
      _ready = true;
    });
  }

  Future<void> _completeGoogleLogin(Uri uri, {bool showError = true}) async {
    if (uri.scheme != 'studikitesz' || uri.host != 'auth') return;
    final key = uri.toString();
    if (_handlingLink || !_handledLinks.add(key)) return;
    _handlingLink = true;
    try {
      final session = await _api.exchangeGoogleLogin(uri);
      await _sessions.saveSession(session);
      if (!mounted) return;
      setState(() => _session = session);
    } on ApiException catch (error) {
      if (showError) _showError(error.message);
    } catch (_) {
      if (showError) {
        _showError('Sign-in could not be completed. Please try again.');
      }
    } finally {
      _handlingLink = false;
    }
  }

  void _showError(String message) {
    if (!mounted) return;
    _messengerKey.currentState
      ?..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _signOut() async {
    await _sessions.clearSession();
    if (mounted) setState(() => _session = null);
  }

  @override
  void dispose() {
    _linkSubscription?.cancel();
    _api.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final scheme =
        ColorScheme.fromSeed(
          seedColor: _green,
          brightness: Brightness.light,
        ).copyWith(
          primary: _green,
          onPrimary: Colors.white,
          surface: _paper,
          onSurface: _ink,
          secondary: _orange,
        );

    return MaterialApp(
      title: 'StudiKitEZ',
      debugShowCheckedModeBanner: false,
      scaffoldMessengerKey: _messengerKey,
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: scheme,
        scaffoldBackgroundColor: _canvas,
        fontFamily: 'Roboto',
        appBarTheme: const AppBarTheme(
          backgroundColor: _canvas,
          foregroundColor: _ink,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          centerTitle: false,
        ),
        navigationBarTheme: NavigationBarThemeData(
          backgroundColor: _paper,
          indicatorColor: _greenSoft,
          labelTextStyle: WidgetStateProperty.resolveWith((states) {
            return TextStyle(
              color: states.contains(WidgetState.selected) ? _green : _muted,
              fontSize: 11,
              fontWeight: states.contains(WidgetState.selected)
                  ? FontWeight.w700
                  : FontWeight.w500,
            );
          }),
        ),
        inputDecorationTheme: InputDecorationTheme(
          filled: true,
          fillColor: _paper,
          contentPadding: const EdgeInsets.symmetric(
            horizontal: 18,
            vertical: 18,
          ),
          border: OutlineInputBorder(
            borderRadius: BorderRadius.circular(18),
            borderSide: const BorderSide(color: _line),
          ),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(18),
            borderSide: const BorderSide(color: _line),
          ),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(18),
            borderSide: const BorderSide(color: _green, width: 1.5),
          ),
        ),
      ),
      home: AnimatedSwitcher(
        duration: const Duration(milliseconds: 420),
        switchInCurve: Curves.easeOutCubic,
        switchOutCurve: Curves.easeInCubic,
        child: !_ready
            ? const SplashScreen(key: ValueKey('splash'))
            : _session == null
            ? AuthScreen(
                key: const ValueKey('auth'),
                api: _api,
                onAuthenticated: (session) async {
                  await _sessions.saveSession(session);
                  if (mounted) setState(() => _session = session);
                },
              )
            : HomeScreen(
                key: const ValueKey('home'),
                api: _api,
                session: _session!,
                onSignOut: _signOut,
              ),
      ),
    );
  }
}

class SplashScreen extends StatefulWidget {
  const SplashScreen({super.key});

  @override
  State<SplashScreen> createState() => _SplashScreenState();
}

class _SplashScreenState extends State<SplashScreen>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1500),
  )..forward();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: _canvas,
    body: Center(
      child: AnimatedBuilder(
        animation: _controller,
        builder: (context, child) => Transform.scale(
          scale: 0.88 + Curves.easeOutBack.transform(_controller.value) * .12,
          child: child,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            SizedBox(
              width: 184,
              height: 184,
              child: AnimatedBuilder(
                animation: _controller,
                builder: (context, _) => CustomPaint(
                  painter: _WaterMarkPainter(
                    fill: Curves.easeInOutCubic.transform(_controller.value),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 22),
            const Text(
              'studikites',
              style: TextStyle(
                color: _ink,
                fontSize: 24,
                letterSpacing: 1.5,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 7),
            const Text(
              'LEARN AT YOUR PACE',
              style: TextStyle(
                color: _muted,
                fontSize: 10,
                letterSpacing: 2.2,
                fontWeight: FontWeight.w700,
              ),
            ),
          ],
        ),
      ),
    ),
  );
}

class _WaterMarkPainter extends CustomPainter {
  const _WaterMarkPainter({required this.fill});

  final double fill;

  @override
  void paint(Canvas canvas, Size size) {
    final baseStyle = TextStyle(
      fontSize: size.height * .9,
      fontWeight: FontWeight.w900,
      height: 1,
      color: const Color(0xFFDCE6DC),
    );
    final filledStyle = baseStyle.copyWith(color: _green);
    final base = TextPainter(
      text: TextSpan(text: 'S', style: baseStyle),
      textDirection: TextDirection.ltr,
    )..layout();
    final filled = TextPainter(
      text: TextSpan(text: 'S', style: filledStyle),
      textDirection: TextDirection.ltr,
    )..layout();
    final offset = Offset(
      (size.width - base.width) / 2,
      (size.height - base.height) / 2,
    );
    base.paint(canvas, offset);
    final top = size.height * (1 - fill);
    canvas.save();
    canvas.clipRect(Rect.fromLTWH(0, top, size.width, size.height - top));
    filled.paint(canvas, offset);
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _WaterMarkPainter oldDelegate) =>
      oldDelegate.fill != fill;
}

class AuthScreen extends StatefulWidget {
  const AuthScreen({
    required this.api,
    required this.onAuthenticated,
    super.key,
  });

  final AppApi api;
  final ValueChanged<AppSession> onAuthenticated;

  @override
  State<AuthScreen> createState() => _AuthScreenState();
}

class _AuthScreenState extends State<AuthScreen> {
  final _phone = TextEditingController();
  final _otp = TextEditingController();
  bool _otpSent = false;
  bool _loading = false;
  String? _error;

  @override
  void dispose() {
    _phone.dispose();
    _otp.dispose();
    super.dispose();
  }

  Future<void> _googleSignIn() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final uri = await widget.api.beginGoogleLogin();
      final opened = await launchUrl(uri, mode: LaunchMode.externalApplication);
      if (!opened) throw const ApiException('Could not open Google sign-in.');
    } catch (error) {
      if (mounted) setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _sendOtp() async {
    final mobile = _phone.text.replaceAll(RegExp(r'\D'), '');
    if (!RegExp(r'^[6-9]\d{9}$').hasMatch(mobile)) {
      setState(() => _error = 'Enter a valid 10-digit Indian mobile number.');
      return;
    }
    await _perform(() async {
      await widget.api.sendOtp(mobile);
      if (mounted) setState(() => _otpSent = true);
    });
  }

  Future<void> _verifyOtp() async {
    final mobile = _phone.text.replaceAll(RegExp(r'\D'), '');
    final code = _otp.text.trim();
    if (!RegExp(r'^\d{4,8}$').hasMatch(code)) {
      setState(() => _error = 'Enter the verification code from your SMS.');
      return;
    }
    await _perform(() async {
      final session = await widget.api.verifyOtp(mobile, code);
      widget.onAuthenticated(session);
    });
  }

  Future<void> _perform(Future<void> Function() action) async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      await action();
    } catch (error) {
      if (mounted) setState(() => _error = error.toString());
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.viewInsetsOf(context).bottom;
    return Scaffold(
      backgroundColor: _canvas,
      body: SafeArea(
        child: AnimatedSwitcher(
          duration: const Duration(milliseconds: 300),
          child: SingleChildScrollView(
            key: ValueKey(_otpSent),
            padding: EdgeInsets.fromLTRB(24, 28, 24, 28 + bottom),
            child: ConstrainedBox(
              constraints: BoxConstraints(
                minHeight: MediaQuery.sizeOf(context).height - 110 - bottom,
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      const BrandMark(size: 48),
                      const SizedBox(width: 11),
                      const Text(
                        'studikites',
                        style: TextStyle(
                          color: _ink,
                          fontSize: 18,
                          fontWeight: FontWeight.w800,
                          letterSpacing: .5,
                        ),
                      ),
                      const Spacer(),
                      const _TinyLabel('STUDY, MADE HUMAN'),
                    ],
                  ),
                  const SizedBox(height: 52),
                  Text(
                    _otpSent ? 'Check your\nmessages.' : 'Make room\nto grow.',
                    style: const TextStyle(
                      height: 1.04,
                      fontSize: 42,
                      letterSpacing: -1.7,
                      color: _ink,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  const SizedBox(height: 15),
                  Text(
                    _otpSent
                        ? 'We sent a one-time code to +91 ${_phone.text}.'
                        : 'Your classes, notes and study circle — all in one calm place.',
                    style: const TextStyle(
                      color: _muted,
                      fontSize: 15,
                      height: 1.55,
                    ),
                  ),
                  const SizedBox(height: 34),
                  if (!_otpSent) ...[
                    _AuthButton(
                      label: 'Continue with Google',
                      icon: Icons.g_mobiledata_rounded,
                      onPressed: _loading ? null : _googleSignIn,
                      secondary: true,
                    ),
                    const SizedBox(height: 14),
                    const _DividerLabel(label: 'OR USE YOUR PHONE'),
                    const SizedBox(height: 17),
                    TextField(
                      controller: _phone,
                      keyboardType: TextInputType.phone,
                      textInputAction: TextInputAction.done,
                      autofillHints: const [AutofillHints.telephoneNumber],
                      maxLength: 10,
                      decoration: const InputDecoration(
                        counterText: '',
                        prefixIcon: Padding(
                          padding: EdgeInsets.only(left: 17, right: 12),
                          child: Text(
                            '+91',
                            style: TextStyle(
                              color: _ink,
                              fontWeight: FontWeight.w700,
                              fontSize: 15,
                            ),
                          ),
                        ),
                        prefixIconConstraints: BoxConstraints(minWidth: 0),
                        hintText: 'Mobile number',
                      ),
                    ),
                    const SizedBox(height: 13),
                    _AuthButton(
                      label: 'Send one-time code',
                      icon: Icons.arrow_forward_rounded,
                      onPressed: _loading ? null : _sendOtp,
                      loading: _loading,
                    ),
                  ] else ...[
                    TextField(
                      controller: _otp,
                      keyboardType: TextInputType.number,
                      textInputAction: TextInputAction.done,
                      autofillHints: const [AutofillHints.oneTimeCode],
                      maxLength: 8,
                      onSubmitted: (_) => _verifyOtp(),
                      decoration: const InputDecoration(
                        counterText: '',
                        hintText: 'Enter verification code',
                        prefixIcon: Icon(Icons.lock_outline_rounded),
                      ),
                    ),
                    const SizedBox(height: 13),
                    _AuthButton(
                      label: 'Verify and continue',
                      icon: Icons.arrow_forward_rounded,
                      onPressed: _loading ? null : _verifyOtp,
                      loading: _loading,
                    ),
                    TextButton(
                      onPressed: _loading
                          ? null
                          : () => setState(() {
                              _otpSent = false;
                              _error = null;
                            }),
                      child: const Text('Change number'),
                    ),
                  ],
                  if (_error != null) ...[
                    const SizedBox(height: 14),
                    _ErrorNotice(message: _error!),
                  ],
                  const SizedBox(height: 25),
                  const Text(
                    'By continuing, you agree to use StudiKitEZ respectfully and keep your account secure.',
                    style: TextStyle(color: _muted, fontSize: 12, height: 1.5),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class HomeScreen extends StatefulWidget {
  const HomeScreen({
    required this.api,
    required this.session,
    required this.onSignOut,
    super.key,
  });

  final AppApi api;
  final AppSession session;
  final VoidCallback onSignOut;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  int _tab = 0;
  late Future<List<StudyBatch>> _batches;

  @override
  void initState() {
    super.initState();
    _batches = widget.api.batches(widget.session);
  }

  Future<void> _reloadBatches() async {
    final request = widget.api.batches(widget.session);
    setState(() => _batches = request);
    await request;
  }

  @override
  Widget build(BuildContext context) {
    final pages = [
      _DashboardPage(
        session: widget.session,
        batches: _batches,
        onExplore: () => setState(() => _tab = 1),
        onRefresh: _reloadBatches,
      ),
      _ExplorePage(batches: _batches, onRefresh: _reloadBatches),
      const _CommunityPage(),
      _ProfilePage(session: widget.session, onSignOut: widget.onSignOut),
    ];
    return Scaffold(
      body: SafeArea(
        bottom: false,
        child: AnimatedSwitcher(
          duration: const Duration(milliseconds: 260),
          switchInCurve: Curves.easeOutCubic,
          transitionBuilder: (child, animation) => FadeTransition(
            opacity: animation,
            child: SlideTransition(
              position: Tween<Offset>(
                begin: const Offset(0, .025),
                end: Offset.zero,
              ).animate(animation),
              child: child,
            ),
          ),
          child: KeyedSubtree(key: ValueKey(_tab), child: pages[_tab]),
        ),
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _tab,
        onDestinationSelected: (index) => setState(() => _tab = index),
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.home_outlined),
            selectedIcon: Icon(Icons.home_rounded),
            label: 'Today',
          ),
          NavigationDestination(
            icon: Icon(Icons.explore_outlined),
            selectedIcon: Icon(Icons.explore_rounded),
            label: 'Explore',
          ),
          NavigationDestination(
            icon: Icon(Icons.forum_outlined),
            selectedIcon: Icon(Icons.forum_rounded),
            label: 'Community',
          ),
          NavigationDestination(
            icon: Icon(Icons.person_outline_rounded),
            selectedIcon: Icon(Icons.person_rounded),
            label: 'Profile',
          ),
        ],
      ),
    );
  }
}

class _DashboardPage extends StatelessWidget {
  const _DashboardPage({
    required this.session,
    required this.batches,
    required this.onExplore,
    required this.onRefresh,
  });

  final AppSession session;
  final Future<List<StudyBatch>> batches;
  final VoidCallback onExplore;
  final Future<void> Function() onRefresh;

  @override
  Widget build(BuildContext context) => RefreshIndicator(
    onRefresh: onRefresh,
    color: _green,
    child: ListView(
      padding: const EdgeInsets.fromLTRB(22, 14, 22, 28),
      children: [
        Row(
          children: [
            const BrandMark(size: 40),
            const SizedBox(width: 11),
            const Text(
              'STUDIKITES',
              style: TextStyle(
                color: _ink,
                letterSpacing: 1.8,
                fontSize: 12,
                fontWeight: FontWeight.w800,
              ),
            ),
            const Spacer(),
            _RoundIconButton(
              icon: Icons.notifications_none_rounded,
              onPressed: () => _showMessage(
                context,
                'Notifications will appear here when they are enabled for your account.',
              ),
            ),
          ],
        ),
        const SizedBox(height: 32),
        Text(
          _greeting(),
          style: const TextStyle(
            color: _muted,
            fontSize: 14,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: 5),
        Text(
          session.displayName.split(' ').first,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: _ink,
            fontSize: 32,
            height: 1.15,
            letterSpacing: -.9,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 24),
        _LearningCard(onExplore: onExplore),
        const SizedBox(height: 30),
        Row(
          children: [
            const Expanded(
              child: _SectionHeading(
                title: 'Find your next class',
                subtitle: 'A good place to start',
              ),
            ),
            TextButton(onPressed: onExplore, child: const Text('Explore')),
          ],
        ),
        const SizedBox(height: 12),
        _BatchPreviewList(batches: batches, onExplore: onExplore),
        const SizedBox(height: 24),
        const _DailyNoteCard(),
      ],
    ),
  );
}

class _LearningCard extends StatelessWidget {
  const _LearningCard({required this.onExplore});

  final VoidCallback onExplore;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.fromLTRB(22, 23, 18, 19),
    decoration: BoxDecoration(
      color: _green,
      borderRadius: BorderRadius.circular(28),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
          decoration: BoxDecoration(
            color: Colors.white.withValues(alpha: .14),
            borderRadius: BorderRadius.circular(30),
          ),
          child: const Text(
            'YOUR STUDY SPACE',
            style: TextStyle(
              color: Colors.white,
              fontSize: 10,
              letterSpacing: 1.3,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
        const SizedBox(height: 18),
        const Text(
          'Small steps.\nReal progress.',
          style: TextStyle(
            color: Colors.white,
            fontSize: 28,
            height: 1.08,
            letterSpacing: -.5,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 9),
        Text(
          'Choose a class and make today count.',
          style: TextStyle(
            color: Colors.white.withValues(alpha: .78),
            fontSize: 13,
          ),
        ),
        const SizedBox(height: 19),
        FilledButton.tonalIcon(
          onPressed: onExplore,
          icon: const Icon(Icons.arrow_forward_rounded, size: 18),
          label: const Text('Explore batches'),
          style: FilledButton.styleFrom(
            backgroundColor: _paper,
            foregroundColor: _green,
            minimumSize: const Size(0, 46),
            padding: const EdgeInsets.symmetric(horizontal: 17),
          ),
        ),
      ],
    ),
  );
}

class _BatchPreviewList extends StatelessWidget {
  const _BatchPreviewList({required this.batches, required this.onExplore});

  final Future<List<StudyBatch>> batches;
  final VoidCallback onExplore;

  @override
  Widget build(BuildContext context) => FutureBuilder<List<StudyBatch>>(
    future: batches,
    builder: (context, snapshot) {
      if (snapshot.connectionState == ConnectionState.waiting) {
        return const _LoadingTile();
      }
      if (snapshot.hasError) {
        return _InlineError(
          message: snapshot.error.toString(),
          onRetry: onExplore,
        );
      }
      final items = snapshot.data ?? const <StudyBatch>[];
      if (items.isEmpty) {
        return _EmptyCard(
          icon: Icons.menu_book_outlined,
          title: 'Your next chapter is waiting',
          body: 'Browse the available batches and find one that fits.',
          action: 'Browse batches',
          onPressed: onExplore,
        );
      }
      return Column(
        children: items
            .take(3)
            .map(
              (batch) => Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: _BatchTile(batch: batch),
              ),
            )
            .toList(),
      );
    },
  );
}

class _ExplorePage extends StatefulWidget {
  const _ExplorePage({required this.batches, required this.onRefresh});

  final Future<List<StudyBatch>> batches;
  final Future<void> Function() onRefresh;

  @override
  State<_ExplorePage> createState() => _ExplorePageState();
}

class _ExplorePageState extends State<_ExplorePage> {
  final _search = TextEditingController();
  String _query = '';

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => RefreshIndicator(
    onRefresh: widget.onRefresh,
    color: _green,
    child: ListView(
      padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
      children: [
        const _TinyLabel('A LITTLE CURIOSITY GOES A LONG WAY'),
        const SizedBox(height: 8),
        const Text(
          'Explore',
          style: TextStyle(
            color: _ink,
            fontSize: 34,
            letterSpacing: -1,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 7),
        const Text(
          'Find a batch that feels right for you.',
          style: TextStyle(color: _muted, fontSize: 14),
        ),
        const SizedBox(height: 22),
        TextField(
          controller: _search,
          onChanged: (value) =>
              setState(() => _query = value.trim().toLowerCase()),
          decoration: const InputDecoration(
            hintText: 'Search batches',
            prefixIcon: Icon(Icons.search_rounded),
          ),
        ),
        const SizedBox(height: 20),
        FutureBuilder<List<StudyBatch>>(
          future: widget.batches,
          builder: (context, snapshot) {
            if (snapshot.connectionState == ConnectionState.waiting) {
              return const _LoadingTile();
            }
            if (snapshot.hasError) {
              return _InlineError(
                message: snapshot.error.toString(),
                onRetry: widget.onRefresh,
              );
            }
            final batches = (snapshot.data ?? const <StudyBatch>[])
                .where(
                  (batch) =>
                      _query.isEmpty ||
                      batch.title.toLowerCase().contains(_query) ||
                      batch.description.toLowerCase().contains(_query),
                )
                .toList();
            if (batches.isEmpty) {
              return _EmptyCard(
                icon: Icons.search_off_rounded,
                title: _query.isEmpty ? 'No batches yet' : 'No matches found',
                body: _query.isEmpty
                    ? 'There are no batches to show right now. Pull down to check again.'
                    : 'Try a different search term.',
                onPressed: widget.onRefresh,
                action: _query.isEmpty ? 'Refresh' : null,
              );
            }
            return Column(
              children: batches
                  .map(
                    (batch) => Padding(
                      padding: const EdgeInsets.only(bottom: 12),
                      child: _BatchTile(batch: batch, roomy: true),
                    ),
                  )
                  .toList(),
            );
          },
        ),
      ],
    ),
  );
}

class _BatchTile extends StatelessWidget {
  const _BatchTile({required this.batch, this.roomy = false});

  final StudyBatch batch;
  final bool roomy;

  @override
  Widget build(BuildContext context) => Material(
    color: _paper,
    borderRadius: BorderRadius.circular(22),
    child: InkWell(
      borderRadius: BorderRadius.circular(22),
      onTap: () => _showMessage(
        context,
        'Batch lessons will open here once course content is connected.',
      ),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Row(
          children: [
            _BatchArtwork(url: batch.thumbnail, size: roomy ? 78 : 66),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    batch.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: _ink,
                      fontSize: 15,
                      height: 1.25,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  if (batch.description.isNotEmpty) ...[
                    const SizedBox(height: 5),
                    Text(
                      batch.description,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: _muted,
                        fontSize: 12,
                        height: 1.35,
                      ),
                    ),
                  ],
                  const SizedBox(height: 9),
                  const _TinyLabel('OPEN BATCH'),
                ],
              ),
            ),
            const SizedBox(width: 8),
            const Icon(Icons.arrow_outward_rounded, color: _green, size: 19),
          ],
        ),
      ),
    ),
  );
}

class _BatchArtwork extends StatelessWidget {
  const _BatchArtwork({required this.url, required this.size});

  final String url;
  final double size;

  @override
  Widget build(BuildContext context) => ClipRRect(
    borderRadius: BorderRadius.circular(16),
    child: SizedBox(
      width: size,
      height: size,
      child: url.startsWith('https://')
          ? Image.network(
              url,
              fit: BoxFit.cover,
              errorBuilder: (context, error, stackTrace) =>
                  const _ArtworkPlaceholder(),
            )
          : const _ArtworkPlaceholder(),
    ),
  );
}

class _ArtworkPlaceholder extends StatelessWidget {
  const _ArtworkPlaceholder();

  @override
  Widget build(BuildContext context) => Container(
    color: _greenSoft,
    child: const Center(
      child: Icon(Icons.auto_stories_rounded, color: _green, size: 26),
    ),
  );
}

class _CommunityPage extends StatelessWidget {
  const _CommunityPage();

  @override
  Widget build(BuildContext context) => ListView(
    padding: const EdgeInsets.fromLTRB(22, 24, 22, 30),
    children: [
      const _TinyLabel('LEARN BETTER, TOGETHER'),
      const SizedBox(height: 8),
      const Text(
        'Community',
        style: TextStyle(
          color: _ink,
          fontSize: 34,
          letterSpacing: -1,
          fontWeight: FontWeight.w800,
        ),
      ),
      const SizedBox(height: 22),
      Container(
        padding: const EdgeInsets.all(22),
        decoration: BoxDecoration(
          color: _greenSoft,
          borderRadius: BorderRadius.circular(26),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const BrandMark(size: 48),
            const SizedBox(height: 22),
            const Text(
              'Your people are part of the progress.',
              style: TextStyle(
                color: _ink,
                fontSize: 24,
                height: 1.15,
                letterSpacing: -.4,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 10),
            const Text(
              'Chat rooms, study groups and live calls are being connected to the StudiKitEZ community.',
              style: TextStyle(color: _muted, fontSize: 14, height: 1.5),
            ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      const _FeatureRow(
        icon: Icons.forum_outlined,
        title: 'Class conversations',
        subtitle: 'A focused place to ask and share',
      ),
      const SizedBox(height: 10),
      const _FeatureRow(
        icon: Icons.call_outlined,
        title: 'Study together live',
        subtitle: 'Join a voice or video session',
      ),
      const SizedBox(height: 10),
      const _FeatureRow(
        icon: Icons.campaign_outlined,
        title: 'Announcements',
        subtitle: 'Important updates in one place',
      ),
    ],
  );
}

class _FeatureRow extends StatelessWidget {
  const _FeatureRow({
    required this.icon,
    required this.title,
    required this.subtitle,
  });

  final IconData icon;
  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
    decoration: BoxDecoration(
      color: _paper,
      borderRadius: BorderRadius.circular(19),
      border: Border.all(color: _line),
    ),
    child: Row(
      children: [
        Icon(icon, color: _green, size: 23),
        const SizedBox(width: 13),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                title,
                style: const TextStyle(
                  color: _ink,
                  fontSize: 14,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 3),
              Text(
                subtitle,
                style: const TextStyle(color: _muted, fontSize: 12),
              ),
            ],
          ),
        ),
      ],
    ),
  );
}

class _ProfilePage extends StatelessWidget {
  const _ProfilePage({required this.session, required this.onSignOut});

  final AppSession session;
  final VoidCallback onSignOut;

  @override
  Widget build(BuildContext context) => ListView(
    padding: const EdgeInsets.fromLTRB(22, 24, 22, 30),
    children: [
      const _TinyLabel('YOUR ACCOUNT'),
      const SizedBox(height: 8),
      const Text(
        'Profile',
        style: TextStyle(
          color: _ink,
          fontSize: 34,
          letterSpacing: -1,
          fontWeight: FontWeight.w800,
        ),
      ),
      const SizedBox(height: 25),
      Container(
        padding: const EdgeInsets.all(20),
        decoration: BoxDecoration(
          color: _paper,
          borderRadius: BorderRadius.circular(24),
          border: Border.all(color: _line),
        ),
        child: Row(
          children: [
            CircleAvatar(
              radius: 29,
              backgroundColor: _greenSoft,
              backgroundImage: session.photoUrl.startsWith('https://')
                  ? NetworkImage(session.photoUrl)
                  : null,
              child: session.photoUrl.isEmpty
                  ? Text(
                      session.displayName.characters.first.toUpperCase(),
                      style: const TextStyle(
                        color: _green,
                        fontSize: 20,
                        fontWeight: FontWeight.w800,
                      ),
                    )
                  : null,
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    session.displayName,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: _ink,
                      fontSize: 17,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    session.email.isNotEmpty ? session.email : session.mobile,
                    style: const TextStyle(color: _muted, fontSize: 12),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      _ProfileOption(
        icon: Icons.verified_user_outlined,
        title: 'Signed in with ${session.provider}',
        subtitle: 'Your account session is stored securely on this device.',
      ),
      const SizedBox(height: 12),
      _ProfileOption(
        icon: Icons.palette_outlined,
        title: 'App appearance',
        subtitle: 'More colour themes are coming soon.',
        onTap: () =>
            _showMessage(context, 'Theme choices will be available here.'),
      ),
      const SizedBox(height: 12),
      const SuperwallUpgradeButton(),
      const SizedBox(height: 26),
      OutlinedButton.icon(
        onPressed: onSignOut,
        icon: const Icon(Icons.logout_rounded),
        label: const Text('Sign out'),
        style: OutlinedButton.styleFrom(
          foregroundColor: _orange,
          side: const BorderSide(color: Color(0xFFE8C9BE)),
          minimumSize: const Size(0, 50),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(16),
          ),
        ),
      ),
    ],
  );
}

class _ProfileOption extends StatelessWidget {
  const _ProfileOption({
    required this.icon,
    required this.title,
    required this.subtitle,
    this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => Material(
    color: _paper,
    borderRadius: BorderRadius.circular(19),
    child: InkWell(
      borderRadius: BorderRadius.circular(19),
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(icon, color: _green, size: 22),
            const SizedBox(width: 13),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(
                      color: _ink,
                      fontSize: 14,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    subtitle,
                    style: const TextStyle(
                      color: _muted,
                      fontSize: 12,
                      height: 1.4,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    ),
  );
}

class _DailyNoteCard extends StatelessWidget {
  const _DailyNoteCard();

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(19),
    decoration: BoxDecoration(
      color: const Color(0xFFF1E9DD),
      borderRadius: BorderRadius.circular(22),
    ),
    child: const Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Icon(Icons.wb_sunny_outlined, color: _orange, size: 22),
        SizedBox(width: 13),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'A note for today',
                style: TextStyle(
                  color: _ink,
                  fontSize: 14,
                  fontWeight: FontWeight.w800,
                ),
              ),
              SizedBox(height: 5),
              Text(
                'You do not have to do it all at once. Just begin.',
                style: TextStyle(color: _muted, fontSize: 13, height: 1.4),
              ),
            ],
          ),
        ),
      ],
    ),
  );
}

class _SectionHeading extends StatelessWidget {
  const _SectionHeading({required this.title, required this.subtitle});

  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Text(
        title,
        style: const TextStyle(
          color: _ink,
          fontSize: 17,
          fontWeight: FontWeight.w800,
        ),
      ),
      const SizedBox(height: 3),
      Text(subtitle, style: const TextStyle(color: _muted, fontSize: 12)),
    ],
  );
}

class _EmptyCard extends StatelessWidget {
  const _EmptyCard({
    required this.icon,
    required this.title,
    required this.body,
    this.action,
    this.onPressed,
  });

  final IconData icon;
  final String title;
  final String body;
  final String? action;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(20),
    decoration: BoxDecoration(
      color: _paper,
      borderRadius: BorderRadius.circular(22),
      border: Border.all(color: _line),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Icon(icon, color: _green, size: 26),
        const SizedBox(height: 13),
        Text(
          title,
          style: const TextStyle(
            color: _ink,
            fontSize: 16,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 5),
        Text(
          body,
          style: const TextStyle(color: _muted, fontSize: 13, height: 1.4),
        ),
        if (action != null && onPressed != null) ...[
          const SizedBox(height: 12),
          TextButton.icon(
            onPressed: onPressed,
            icon: const Icon(Icons.arrow_forward_rounded, size: 17),
            label: Text(action!),
          ),
        ],
      ],
    ),
  );
}

class _LoadingTile extends StatelessWidget {
  const _LoadingTile();

  @override
  Widget build(BuildContext context) => Container(
    height: 96,
    decoration: BoxDecoration(
      color: const Color(0xFFECEBE5),
      borderRadius: BorderRadius.circular(22),
    ),
    child: const Center(
      child: SizedBox(
        width: 21,
        height: 21,
        child: CircularProgressIndicator(strokeWidth: 2, color: _green),
      ),
    ),
  );
}

class _InlineError extends StatelessWidget {
  const _InlineError({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) => _EmptyCard(
    icon: Icons.cloud_off_outlined,
    title: 'Could not load batches',
    body: message,
    action: 'Try again',
    onPressed: onRetry,
  );
}

class _AuthButton extends StatelessWidget {
  const _AuthButton({
    required this.label,
    required this.icon,
    required this.onPressed,
    this.loading = false,
    this.secondary = false,
  });

  final String label;
  final IconData icon;
  final VoidCallback? onPressed;
  final bool loading;
  final bool secondary;

  @override
  Widget build(BuildContext context) {
    final shape = RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(17),
      side: secondary ? const BorderSide(color: _line) : BorderSide.none,
    );
    return SizedBox(
      width: double.infinity,
      height: 54,
      child: secondary
          ? OutlinedButton.icon(
              onPressed: onPressed,
              icon: Icon(icon, size: 24, color: _ink),
              label: Text(label),
              style: OutlinedButton.styleFrom(
                foregroundColor: _ink,
                backgroundColor: _paper,
                side: const BorderSide(color: _line),
                shape: shape,
                textStyle: const TextStyle(fontWeight: FontWeight.w700),
              ),
            )
          : FilledButton.icon(
              onPressed: onPressed,
              icon: loading
                  ? const SizedBox(
                      height: 18,
                      width: 18,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        color: Colors.white,
                      ),
                    )
                  : Icon(icon, size: 19),
              label: Text(label),
              style: FilledButton.styleFrom(
                backgroundColor: _green,
                foregroundColor: Colors.white,
                shape: shape,
                textStyle: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
    );
  }
}

class _DividerLabel extends StatelessWidget {
  const _DividerLabel({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      const Expanded(child: Divider(color: _line)),
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 13),
        child: Text(
          label,
          style: const TextStyle(
            color: _muted,
            fontSize: 9,
            letterSpacing: 1.3,
            fontWeight: FontWeight.w800,
          ),
        ),
      ),
      const Expanded(child: Divider(color: _line)),
    ],
  );
}

class _ErrorNotice extends StatelessWidget {
  const _ErrorNotice({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(13),
    decoration: BoxDecoration(
      color: const Color(0xFFFFEDE7),
      borderRadius: BorderRadius.circular(14),
    ),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(Icons.info_outline_rounded, color: _orange, size: 19),
        const SizedBox(width: 9),
        Expanded(
          child: Text(
            message,
            style: const TextStyle(
              color: Color(0xFF7C3A2D),
              fontSize: 12,
              height: 1.4,
            ),
          ),
        ),
      ],
    ),
  );
}

class _TinyLabel extends StatelessWidget {
  const _TinyLabel(this.text);

  final String text;

  @override
  Widget build(BuildContext context) => Text(
    text,
    style: const TextStyle(
      color: _muted,
      fontSize: 9,
      letterSpacing: 1.25,
      fontWeight: FontWeight.w800,
    ),
  );
}

class BrandMark extends StatelessWidget {
  const BrandMark({required this.size, super.key});

  final double size;

  @override
  Widget build(BuildContext context) => Container(
    width: size,
    height: size,
    decoration: BoxDecoration(
      color: _green,
      borderRadius: BorderRadius.circular(size * .32),
    ),
    alignment: Alignment.center,
    child: Text(
      'S',
      style: TextStyle(
        color: Colors.white,
        fontSize: size * .72,
        height: 1,
        fontWeight: FontWeight.w900,
      ),
    ),
  );
}

class _RoundIconButton extends StatelessWidget {
  const _RoundIconButton({required this.icon, required this.onPressed});

  final IconData icon;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) => Material(
    color: _paper,
    shape: const CircleBorder(),
    child: InkWell(
      customBorder: const CircleBorder(),
      onTap: onPressed,
      child: SizedBox(
        width: 43,
        height: 43,
        child: Icon(icon, color: _ink, size: 21),
      ),
    ),
  );
}

void _showMessage(BuildContext context, String message) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message)));
}

String _greeting() {
  final hour = DateTime.now().hour;
  if (hour < 12) return 'Good morning,';
  if (hour < 17) return 'Good afternoon,';
  return 'Good evening,';
}
