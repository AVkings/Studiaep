import 'dart:convert';
import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'models.dart';

class SessionStore {
  const SessionStore();

  static const _storage = FlutterSecureStorage();
  static const _sessionKey = 'session';
  static const _pendingStateKey = 'pending_google_state';
  static const _deviceIdKey = 'device_id';

  Future<AppSession?> readSession() async {
    final raw = await _storage.read(key: _sessionKey);
    if (raw == null || raw.isEmpty) return null;
    try {
      return AppSession.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } on FormatException {
      await _storage.delete(key: _sessionKey);
      return null;
    } on TypeError {
      await _storage.delete(key: _sessionKey);
      return null;
    }
  }

  Future<void> saveSession(AppSession session) =>
      _storage.write(key: _sessionKey, value: jsonEncode(session.toJson()));

  Future<void> clearSession() async {
    await _storage.delete(key: _sessionKey);
    await _storage.delete(key: _pendingStateKey);
  }

  Future<void> setPendingGoogleState(String state) =>
      _storage.write(key: _pendingStateKey, value: state);

  Future<String?> readPendingGoogleState() =>
      _storage.read(key: _pendingStateKey);

  Future<void> clearPendingGoogleState() =>
      _storage.delete(key: _pendingStateKey);

  Future<String> deviceId() async {
    final saved = await _storage.read(key: _deviceIdKey);
    if (saved != null && saved.isNotEmpty) return saved;

    final random = Random.secure();
    final id =
        'dev_${List<int>.generate(24, (_) => random.nextInt(16)).map((n) => n.toRadixString(16)).join()}';
    await _storage.write(key: _deviceIdKey, value: id);
    return id;
  }
}
