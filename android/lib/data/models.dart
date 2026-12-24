class AppSession {
  const AppSession({
    required this.uid,
    required this.provider,
    required this.sessionToken,
    this.name = '',
    this.email = '',
    this.mobile = '',
    this.photoUrl = '',
  });

  final String uid;
  final String provider;
  final String sessionToken;
  final String name;
  final String email;
  final String mobile;
  final String photoUrl;

  factory AppSession.fromLoginResponse(
    Map<String, dynamic> root, {
    String fallbackProvider = 'google',
  }) {
    final data = asMap(root['data']);
    final user = asMap(root['user'] ?? data['user']);
    final email = value(user, 'email', fallback: value(root, 'email'));
    return AppSession(
      uid: value(user, 'uid', fallback: value(root, 'uid')),
      provider: value(
        user,
        'provider',
        fallback: value(root, 'provider', fallback: fallbackProvider),
      ),
      sessionToken: value(
        root,
        'session',
        fallback: value(root, 'skSession', fallback: value(data, 'session')),
      ),
      name: value(
        user,
        'displayName',
        fallback: value(
          user,
          'name',
          fallback: value(
            root,
            'displayName',
            fallback: email.isEmpty ? '' : email.split('@').first,
          ),
        ),
      ),
      email: email,
      mobile: value(user, 'mobile', fallback: value(root, 'mobile')),
      photoUrl: value(user, 'photoURL', fallback: value(root, 'photoURL')),
    );
  }

  factory AppSession.fromJson(Map<String, dynamic> json) => AppSession(
    uid: value(json, 'uid'),
    provider: value(json, 'provider', fallback: 'phone'),
    sessionToken: value(json, 'sessionToken'),
    name: value(json, 'name'),
    email: value(json, 'email'),
    mobile: value(json, 'mobile'),
    photoUrl: value(json, 'photoUrl'),
  );

  Map<String, dynamic> toJson() => {
    'uid': uid,
    'provider': provider,
    'sessionToken': sessionToken,
    'name': name,
    'email': email,
    'mobile': mobile,
    'photoUrl': photoUrl,
  };

  String get displayName {
    if (name.trim().isNotEmpty) return name.trim();
    if (email.trim().isNotEmpty) return email.split('@').first;
    if (mobile.trim().isNotEmpty) return mobile;
    return 'Learner';
  }
}

class StudyBatch {
  const StudyBatch({
    required this.id,
    required this.title,
    this.thumbnail = '',
    this.description = '',
  });

  final String id;
  final String title;
  final String thumbnail;
  final String description;

  factory StudyBatch.fromJson(Map<String, dynamic> json) => StudyBatch(
    id: value(
      json,
      'id',
      fallback: value(json, 'batch_id', fallback: value(json, 'courseId')),
    ),
    title: value(
      json,
      'title',
      fallback: value(json, 'name', fallback: 'Untitled batch'),
    ),
    thumbnail: value(json, 'thumbnail', fallback: value(json, 'image')),
    description: value(json, 'description', fallback: value(json, 'subtitle')),
  );
}

Map<String, dynamic> asMap(Object? value) =>
    value is Map ? Map<String, dynamic>.from(value) : <String, dynamic>{};

List<dynamic> asList(Object? value) => value is List ? value : const [];

String value(Map<String, dynamic> json, String key, {String fallback = ''}) {
  final item = json[key];
  if (item == null || item.toString().trim().isEmpty) return fallback;
  return item.toString().trim();
}
