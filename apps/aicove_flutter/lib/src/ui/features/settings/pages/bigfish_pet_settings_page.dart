import 'package:flutter/foundation.dart' show TargetPlatform, defaultTargetPlatform;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// Android desktop-pet controls connected to the native PetOverlayService.
class BigFishPetSettingsPage extends StatefulWidget {
  const BigFishPetSettingsPage({super.key});

  @override
  State<BigFishPetSettingsPage> createState() => _BigFishPetSettingsPageState();
}

class _BigFishPetSettingsPageState extends State<BigFishPetSettingsPage>
    with WidgetsBindingObserver {
  static const MethodChannel _channel = MethodChannel('aicove/pet_overlay');

  bool _hasPermission = false;
  bool _isRunning = false;
  bool _busy = false;
  String? _error;
  double _petWidthDp = 140;
  List<Map<String, dynamic>> _petAssets = [];

  bool get _isAndroid => defaultTargetPlatform == TargetPlatform.android;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refreshPermission();
    _loadPetSize();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refreshPermission();
    }
  }
  Future<void> _loadPetSize() async {
    if (!_isAndroid) return;
    try {
      final width = await _channel.invokeMethod<int>('getSize') ?? 140;
      if (!mounted) return;
      setState(() {
_petWidthDp = width.toDouble().clamp(40.0, 280.0);
      });
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '讀取桌寵尺寸失敗');
    } on MissingPluginException {
      if (!mounted) return;
      setState(() => _error = '目前安裝版本尚未包含尺寸設定功能，請重新建置 APK。');
    }
  }

  Future<void> _savePetSize(double value) async {
    final widthDp = value.round();
    try {
      await _channel.invokeMethod<void>(
        'setSize',
        <String, dynamic>{'widthDp': widthDp},
      );
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '調整桌寵尺寸失敗');
    } on MissingPluginException {
      if (!mounted) return;
      setState(() => _error = '目前安裝版本尚未包含尺寸設定功能，請重新建置 APK。');
    }
  }

  Future<void> _refreshPermission() async {
    if (!_isAndroid) return;
    try {
      final granted =
          await _channel.invokeMethod<bool>('hasPermission') ?? false;
      if (!mounted) return;
      setState(() {
        _hasPermission = granted;
        _error = null;
      });
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '讀取懸浮窗權限失敗');
    } on MissingPluginException {
      if (!mounted) return;
      setState(() => _error = '目前安裝版本尚未包含桌寵原生功能，請重新建置 APK。');
    }
  }

  Future<void> _requestPermission() async {
    if (!_isAndroid || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await _channel.invokeMethod<void>('requestPermission');
    } on PlatformException catch (e) {
      if (mounted) {
        setState(() => _error = e.message ?? '無法開啟系統權限設定');
      }
    } on MissingPluginException {
      if (mounted) {
        setState(() => _error = '目前安裝版本尚未包含桌寵原生功能，請重新建置 APK。');
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _startPet() async {
    if (!_isAndroid || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final granted =
          await _channel.invokeMethod<bool>('hasPermission') ?? false;
      if (!mounted) return;
      setState(() => _hasPermission = granted);
      if (!granted) {
        await _requestPermission();
        return;
      }

      await _channel.invokeMethod<void>('start');
      if (!mounted) return;
      setState(() => _isRunning = true);
      _showMessage('大肥魚已啟動（目前是測試版文字外觀）');
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '啟動桌寵失敗');
    } on MissingPluginException {
      if (mounted) {
        setState(() => _error = '找不到桌寵原生服務，請確認已安裝最新測試 APK。');
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _stopPet() async {
    if (!_isAndroid || _busy) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await _channel.invokeMethod<void>('stop');
      if (!mounted) return;
      setState(() => _isRunning = false);
      _showMessage('桌寵已關閉');
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '關閉桌寵失敗');
    } on MissingPluginException {
      if (mounted) {
        setState(() => _error = '找不到桌寵原生服務，請確認已安裝最新測試 APK。');
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }
  Future<void> _importPetAssets() async {
    if (!_isAndroid || _busy) return;

    setState(() {
      _busy = true;
      _error = null;
    });

    try {
      final result =
          await _channel.invokeMethod<List<dynamic>>('pickPetAssets');

      final imported = (result ?? [])
          .whereType<Map>()
          .map((item) => Map<String, dynamic>.from(item))
          .toList();

      if (!mounted) return;

      setState(() {
        _petAssets.addAll(imported);
      });

      _showMessage(
        imported.isEmpty
            ? '沒有匯入素材'
            : '成功匯入 ${imported.length} 個素材',
      );
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _error = e.message ?? '素材匯入失敗');
    } on MissingPluginException {
      if (!mounted) return;
      setState(() => _error = '目前 APK 尚未包含素材匯入功能，請重新建置。');
    } finally {
      if (mounted) {
        setState(() => _busy = false);
      }
    }
  }

  void _showMessage(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;

    return Scaffold(
      appBar: AppBar(
        title: const Text('大肥魚桌寵'),
        leading: const BackButton(),
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 28),
          children: [
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(Icons.pets_rounded,
                            color: colors.primary, size: 28),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            '讓大肥魚待在其他 App 上層',
                            style: theme.textTheme.titleMedium,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 10),
                    const Text(
                      '桌寵會以懸浮視窗顯示在手機畫面上。這個功能沿用目前 AIcove 的應用程式與聊天資料，不會建立第二個角色或聊天。',
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 14),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('懸浮窗權限', style: theme.textTheme.titleMedium),
                    const SizedBox(height: 10),
                    Row(
                      children: [
                        Icon(
                          _hasPermission
                              ? Icons.check_circle_rounded
                              : Icons.info_outline_rounded,
                          color: _hasPermission
                              ? Colors.green
                              : colors.secondary,
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            _hasPermission
                                ? '已允許顯示在其他應用程式上層'
                                : '尚未允許',
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    SizedBox(
                      width: double.infinity,
                      child: OutlinedButton.icon(
                        onPressed:
                            !_isAndroid || _busy ? null : _requestPermission,
                        icon: const Icon(Icons.open_in_new_rounded),
                        label: const Text('前往系統設定授予權限'),
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '開啟系統頁面後，找到 AIcove，允許「顯示在其他應用程式上層」，再返回這裡。',
                      style: theme.textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('桌寵素材庫', style: theme.textTheme.titleMedium),
                    const SizedBox(height: 8),
                    Text('已匯入 ${_petAssets.length} 個素材'),
                    const SizedBox(height: 12),
                    SizedBox(
                      width: double.infinity,
                      child: FilledButton.icon(
                        onPressed: !_isAndroid || _busy
                            ? null
                            : _importPetAssets,
                        icon: const Icon(Icons.add_photo_alternate_rounded),
                        label: const Text('匯入 PNG / GIF / WebP'),
                      ),
                    ),
                    if (_petAssets.isNotEmpty) ...[
                      const SizedBox(height: 12),
                      ..._petAssets.map(
                        (asset) => ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: const Icon(Icons.image_rounded),
                          title: Text(
                            asset['name']?.toString() ?? '未命名素材',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                          ),
                          subtitle: Text(
                            '${asset['mimeType'] ?? '未知格式'} · '
                            '${((asset['size'] as num?)?.toInt() ?? 0) ~/ 1024} KB',
                          ),
                        ),
                      ),
                    ] else ...[
                      const Padding(
                        padding: EdgeInsets.symmetric(vertical: 12),
                        child: Text('尚未匯入素材。'),
                      ),
                    ],
                    Text(
                      '匯入的素材會儲存在 AIcove 私有資料夾中。',
                      style: theme.textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('桌寵大小', style: theme.textTheme.titleMedium),
                    const SizedBox(height: 8),
                    Text('寬度：${_petWidthDp.round()} dp'),
Slider(
  min: 40,
  max: 280,
  divisions: 48,
                      value: _petWidthDp,
                      label: '${_petWidthDp.round()} dp',
                      onChanged: (value) {
                        setState(() {
                          _petWidthDp = value;
                        });
                      },
                      onChangeEnd: _savePetSize,
                    ),
                    const Text(
                      '調整大肥魚在手機畫面上的顯示大小。',
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 14),
            Card(
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('桌寵控制', style: theme.textTheme.titleMedium),
                    const SizedBox(height: 8),
                    Text(_isRunning ? '目前狀態：已要求啟動' : '目前狀態：未啟動'),
                    const SizedBox(height: 12),
                    SizedBox(
                      width: double.infinity,
                      child: FilledButton.icon(
                        onPressed: !_isAndroid ||
                                _busy ||
                                _isRunning ||
                                !_hasPermission
                            ? null
                            : _startPet,
                        icon: const Icon(Icons.play_arrow_rounded),
                        label: const Text('啟動大肥魚'),
                      ),
                    ),
                    const SizedBox(height: 8),
                    SizedBox(
                      width: double.infinity,
                      child: OutlinedButton.icon(
                        onPressed:
                            !_isAndroid || _busy || !_isRunning ? null : _stopPet,
                        icon: const Icon(Icons.stop_rounded),
                        label: const Text('關閉桌寵'),
                      ),
                    ),
                  ],
                ),
              ),
            ),
            if (!_isAndroid) ...[
              const SizedBox(height: 12),
              const Text('這個控制功能目前只支援 Android。'),
            ],
            if (_error != null) ...[
              const SizedBox(height: 12),
              Text(_error!, style: TextStyle(color: colors.error)),
            ],
            const SizedBox(height: 12),
            Text(
              '目前是第一版測試介面：啟動後會先顯示原生服務內的文字佔位內容。大肥魚透明立繪、聊天氣泡，以及點擊後返回指定聊天，會在後續階段接上。',
              style: theme.textTheme.bodySmall,
            ),
          ],
        ),
      ),
    );
  }
}
