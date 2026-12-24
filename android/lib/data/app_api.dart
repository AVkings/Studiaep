import 'dart:convert';
import 'dart:math';

import 'package:http/http.dart' as http;

import 'models.dart';
import 'session_store.dart';

const _apiBase = 'https://api.studikitesz.workers.dev';
const _siteBase = 'https://studikitesz.pages.dev';
const _appVersion = '2.0';

class ApiException implements Exception {
  const ApiException(this.message, {this.statusCode});

  final String message;
  final int? statusCode;

  @override
  String toString() => message;
}

class AppApi {
  AppApi(this._sessions, {http.Client? client})
    : _client = client ?? http.Client();

  final SessionStore _sessions;
  final http.Client _client;

  static const _appKey = String.fromEnvironment('STUDIKITES_APP_API_KEY');

  Uri get _siteAuthUriBase => Uri.parse('$_siteBase/app-auth');

  Future<Uri> beginGoogleLogin() async {
    final state = _randomToken(24);
    await _sessions.setPendingGoogleState(state);
    return _siteAuthUriBase.replace(
      queryParameters: {
        'app': 'studikitesz',
        'redirect': 'studikitesz://auth',
        'state': state,
      },
    );
  }

  Future<AppSession> exchangeGoogleLogin(Uri callback) async {
    final code = callback.queryParameters['code']?.trim() ?? '';
    final state = callback.queryParameters['state']?.trim() ?? '';
    if (code.isEmpty) {
      throw const ApiException('The sign-in link did not include a code.');
    }
    final expectedState = await _sessions.readPendingGoogleState();
    if (expectedState == null ||
        expectedState.isEmpty ||
        state != expectedState) {
      throw const ApiException(
        'Sign-in could not be verified. Please try again.',
      );
    }
    await _sessions.clearPendingGoogleState();
    final response = await _post('/api/auth/app-login', {
      'action': 'exchange',
      'code': code,
    });
    final session = AppSession.fromLoginResponse(response);
    _requireSession(session);
    return session;
  }

  Future<void> sendOtp(String mobile) async {
    final deviceId = await _sessions.deviceId();
    await _post('/api/auth/send-otp', {
      'mobile': mobile,
      'deviceId': deviceId,
    }, siteProof: true);
  }

  Future<AppSession> verifyOtp(String mobile, String otp) async {
    final deviceId = await _sessions.deviceId();
    final response = await _post('/api/auth/verify-otp', {
      'mobile': mobile,
      'otp': otp,
      'deviceId': deviceId,
    }, siteProof: true);
    final session = AppSession.fromLoginResponse(
      response,
      fallbackProvider: 'phone',
    );
    final verified = AppSession(
      uid: session.uid.isEmpty ? 'phone_$mobile' : session.uid,
      provider: 'phone',
      sessionToken: session.sessionToken,
      name: session.name,
      email: session.email,
      mobile: session.mobile.isEmpty ? mobile : session.mobile,
      photoUrl: session.photoUrl,
    );
    _requireSession(verified);
    return verified;
  }

  Future<List<StudyBatch>> batches(AppSession session) async {
    final root = await _get(
      '/api/courses/batches',
      headers: _sessionHeaders(session),
    );
    final data = _asMap(root['data']);
    final values = <dynamic>[
      ..._asList(root['new']),
      ..._asList(root['old']),
      ..._asList(root['batches']),
      ..._asList(data['new']),
      ..._asList(data['old']),
      ..._asList(data['batches']),
    ];
    final seen = <String>{};
    return values
        .whereType<Map>()
        .map((item) => StudyBatch.fromJson(Map<String, dynamic>.from(item)))
        .where((batch) => batch.id.isNotEmpty && seen.add(batch.id))
        .toList(growable: false);
  }

  void close() => _client.close();

  Future<Map<String, dynamic>> _get(
    String path, {
    Map<String, String> headers = const {},
  }) async {
    final response = await _client.get(
      Uri.parse('$_apiBase$path'),
      headers: _headers()..addAll(headers),
    );
    return _decode(response);
  }

  Future<Map<String, dynamic>> _post(
    String path,
    Map<String, dynamic> body, {
    Map<String, String> headers = const {},
    bool siteProof = false,
  }) async {
    final requestHeaders = _headers()..addAll(headers);
    if (siteProof) {
      requestHeaders['X-SK-Site'] = await _siteToken();
    }
    final response = await _client.post(
      Uri.parse('$_apiBase$path'),
      headers: requestHeaders,
      body: jsonEncode(body),
    );
    return _decode(response);
  }

  Future<String> _siteToken() async {
    ApiException? lastError;
    for (final path in ['/api/site/boot', '/api/site-boot']) {
      try {
        final response = await _client.get(
          Uri.parse('$_apiBase$path'),
          headers: _headers(),
        );
        final body = _decode(response);
        final token = _value(body, 'token');
        if (token.isEmpty) {
          throw const ApiException(
            'The sign-in service did not issue a site token.',
          );
        }
        return token;
      } on ApiException catch (error) {
        lastError = error;
        if (error.statusCode != 404 && error.statusCode != 405) rethrow;
      }
    }
    throw lastError ??
        const ApiException('Could not connect to the sign-in service.');
  }

  Map<String, String> _headers() => {
    'Accept': 'application/json',
    'Content-Type': 'application/json; charset=utf-8',
    'User-Agent': 'StudiKitEZ/2.0 (Android)',
    'X-SK-App-Version': _appVersion,
    if (_appKey.isNotEmpty) 'X-SK-App-Key': _appKey,
  };

  Map<String, String> _sessionHeaders(AppSession session) => {
    'X-SK-Session': session.sessionToken,
  };

  Map<String, dynamic> _decode(http.Response response) {
    Map<String, dynamic> body = {};
    try {
      final decoded = jsonDecode(response.body);
      if (decoded is Map) body = Map<String, dynamic>.from(decoded);
    } on FormatException {
      if (response.statusCode < 200 || response.statusCode >= 300) {
        throw ApiException(
          'The server returned an unexpected response (${response.statusCode}).',
          statusCode: response.statusCode,
        );
      }
      throw const ApiException('The server returned invalid data.');
    }

    if (response.statusCode < 200 || response.statusCode >= 300) {
      final error = _value(
        body,
        'error',
        fallback: _value(
          body,
          'message',
          fallback: 'Request failed. Please try again.',
        ),
      );
      throw ApiException(error, statusCode: response.statusCode);
    }
    return body;
  }
}

void _requireSession(AppSession session) {
  if (session.sessionToken.isEmpty) {
    throw const ApiException('A secure sign-in session could not be created.');
  }
}

String _randomToken(int length) {
  final random = Random.secure();
  return List<int>.generate(
    length,
    (_) => random.nextInt(256),
  ).map((value) => value.toRadixString(16).padLeft(2, '0')).join();
}

Map<String, dynamic> _asMap(Object? input) => asMap(input);

List<dynamic> _asList(Object? input) => asList(input);

String _value(Map<String, dynamic> json, String key, {String fallback = ''}) =>
    value(json, key, fallback: fallback);
