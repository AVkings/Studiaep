import 'package:flutter_test/flutter_test.dart';
import 'package:studikitez_android/data/models.dart';

void main() {
  group('AppSession.fromLoginResponse', () {
    test('reads the app-auth exchange response shape', () {
      final session = AppSession.fromLoginResponse({
        'session': 'signed-session',
        'uid': 'learner-17',
        'provider': 'google',
        'user': {
          'email': 'learner@example.com',
          'displayName': 'A Learner',
          'photoURL': 'https://example.com/avatar.png',
        },
      });

      expect(session.sessionToken, 'signed-session');
      expect(session.uid, 'learner-17');
      expect(session.displayName, 'A Learner');
      expect(session.email, 'learner@example.com');
      expect(session.photoUrl, 'https://example.com/avatar.png');
    });

    test(
      'reads the nested OTP response and falls back to the phone identity',
      () {
        final session = AppSession.fromLoginResponse({
          'data': {
            'session': 'phone-session',
            'user': {'mobile': '9876543210'},
          },
        }, fallbackProvider: 'phone');

        expect(session.sessionToken, 'phone-session');
        expect(session.provider, 'phone');
        expect(session.mobile, '9876543210');
      },
    );
  });
}
