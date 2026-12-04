import 'package:flutter/material.dart';
import 'package:flutter_bloc/flutter_bloc.dart';

import '../../domain/models/delivery_models.dart';
import '../../domain/repositories/delivery_repository.dart';
import '../cubit/delivery_batch_cubit.dart';
import '../cubit/delivery_batch_state.dart';
import '../widgets/delivery_prototype_widgets.dart';

class DeliveryBatchManagementPage extends StatelessWidget {
  const DeliveryBatchManagementPage({super.key, required this.batchId});
  final String batchId;

  @override
  Widget build(BuildContext context) {
    return BlocProvider(
      create:
          (context) =>
              DeliveryBatchCubit(context.read<DeliveryRepository>())
                ..load(batchId),
      child: _BatchManagementView(batchId: batchId),
    );
  }
}

class _BatchManagementView extends StatelessWidget {
  const _BatchManagementView({required this.batchId});
  final String batchId;

  @override
  Widget build(BuildContext context) {
    return BlocConsumer<DeliveryBatchCubit, DeliveryBatchState>(
      listenWhen:
          (a, b) =>
              a.errorMessage != b.errorMessage ||
              a.infoMessage != b.infoMessage,
      listener: (context, state) {
        final message = state.errorMessage ?? state.infoMessage;
        if (message == null) return;
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(message)));
        context.read<DeliveryBatchCubit>().clearFeedback();
      },
      builder:
          (context, state) => Scaffold(
            appBar: AppBar(title: const Text('Batch Management')),
            body: DeliveryPrototypeBody(child: _content(context, state)),
          ),
    );
  }

  Widget _content(BuildContext context, DeliveryBatchState state) {
    if (state.status == DeliveryBatchViewStatus.loading ||
        state.status == DeliveryBatchViewStatus.initial) {
      return const Center(
        child: Padding(
          padding: EdgeInsets.all(48),
          child: CircularProgressIndicator(),
        ),
      );
    }
    if (state.status == DeliveryBatchViewStatus.failure &&
        state.batch == null) {
      return DeliveryErrorCard(
        message: state.errorMessage ?? 'Unable to load batch.',
        onRetry: () => context.read<DeliveryBatchCubit>().load(batchId),
      );
    }
    final batch = state.batch;
    if (batch == null) return const Text('No active batch to manage.');
    final remaining = batch.stops.where(
      (stop) =>
          stop.status != DeliveryStopStatus.delivered &&
          stop.status != DeliveryStopStatus.failed,
    );
    final nextStop = remaining.isEmpty ? null : remaining.first;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(batch.batchId, style: Theme.of(context).textTheme.titleLarge),
        const SizedBox(height: 12),
        if (nextStop != null) ...[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Next stop',
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  const SizedBox(height: 4),
                  Text(
                    nextStop.status == DeliveryStopStatus.pending
                        ? 'Pick up at ${nextStop.restaurantName}'
                        : 'Deliver to ${nextStop.deliveryAddress}',
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
        ],
        _ProgressHeader(batch: batch),
        const SizedBox(height: 18),
        ...batch.stops.map(
          (stop) => Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: _ManageStopCard(
              stop: stop,
              busy: state.isBusy,
              pending: state.isBusy && state.pendingOrderId == stop.orderId,
            ),
          ),
        ),
      ],
    );
  }
}

class _ProgressHeader extends StatelessWidget {
  const _ProgressHeader({required this.batch});
  final DeliveryBatch batch;
  @override
  Widget build(BuildContext context) {
    final completed =
        batch.stops
            .where((stop) => stop.status == DeliveryStopStatus.delivered)
            .length;
    final pickedUp =
        batch.stops
            .where(
              (stop) =>
                  stop.status == DeliveryStopStatus.pickedUp ||
                  stop.status == DeliveryStopStatus.delivering ||
                  stop.status == DeliveryStopStatus.delivered,
            )
            .length;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Batch progress',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 8),
            Text(
              '$pickedUp of ${batch.stops.length} picked up · $completed delivered',
            ),
            const SizedBox(height: 8),
            LinearProgressIndicator(
              value: batch.stops.isEmpty ? 0 : completed / batch.stops.length,
              semanticsLabel:
                  '$completed of ${batch.stops.length} deliveries complete',
            ),
          ],
        ),
      ),
    );
  }
}

class _ManageStopCard extends StatelessWidget {
  const _ManageStopCard({
    required this.stop,
    required this.busy,
    required this.pending,
  });
  final DeliveryStop stop;
  final bool busy;
  final bool pending;
  @override
  Widget build(BuildContext context) {
    final cubit = context.read<DeliveryBatchCubit>();
    final canPickup = stop.status == DeliveryStopStatus.pending;
    final canDeliver =
        stop.status == DeliveryStopStatus.pickedUp ||
        stop.status == DeliveryStopStatus.delivering;
    final canFail = canDeliver;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              stop.restaurantName,
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 4),
            Text(stop.deliveryAddress),
            const SizedBox(height: 4),
            Text(
              'Order ${stop.orderId} · ${switch (stop.status) {
                DeliveryStopStatus.pending => 'Awaiting pickup',
                DeliveryStopStatus.pickedUp => 'Picked up',
                DeliveryStopStatus.delivering => 'On the way',
                DeliveryStopStatus.delivered => 'Delivered',
                DeliveryStopStatus.failed => 'Failed',
                DeliveryStopStatus.unknown => 'Status unavailable',
              }}',
            ),
            const SizedBox(height: 12),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                FilledButton.tonal(
                  onPressed:
                      busy || !canPickup
                          ? null
                          : () => cubit.markPickup(stop.orderId),
                  child: const Text('Picked up'),
                ),
                FilledButton(
                  onPressed:
                      busy || !canDeliver
                          ? null
                          : () => _confirmDelivered(context, cubit),
                  child: const Text('Delivered'),
                ),
                OutlinedButton(
                  onPressed:
                      busy || !canFail
                          ? null
                          : () => _reportFailure(context, cubit),
                  child: const Text('Report failure'),
                ),
              ],
            ),
            if (pending) ...[
              const SizedBox(height: 12),
              const LinearProgressIndicator(),
            ],
          ],
        ),
      ),
    );
  }

  Future<void> _confirmDelivered(
    BuildContext context,
    DeliveryBatchCubit cubit,
  ) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder:
          (dialogContext) => AlertDialog(
            title: const Text('Mark delivery complete?'),
            content: Text(
              'Confirm delivery for ${stop.restaurantName}, order ${stop.orderId}, to ${stop.deliveryAddress}.',
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Mark delivered'),
              ),
            ],
          ),
    );
    if (confirmed == true && context.mounted) {
      await cubit.markDelivered(stop.orderId);
    }
  }

  Future<void> _reportFailure(
    BuildContext context,
    DeliveryBatchCubit cubit,
  ) async {
    final controller = TextEditingController();
    final confirmed = await showDialog<bool>(
      context: context,
      builder:
          (context) => AlertDialog(
            title: const Text('Report delivery failure'),
            content: TextField(
              controller: controller,
              maxLength: 200,
              decoration: const InputDecoration(
                labelText: 'Reason (optional)',
                hintText: 'Unable to reach customer',
              ),
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(context, false),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(context, true),
                child: const Text('Report'),
              ),
            ],
          ),
    );
    final reason = controller.text.trim();
    controller.dispose();
    if (confirmed == true && context.mounted) {
      await cubit.markFailed(
        stop.orderId,
        reason: reason.isEmpty ? null : reason,
      );
    }
  }
}
