-- Demo dataset (portfolio demo, S9): production history with dates relative to now().
--
-- Loaded once by com.enigcode.frozen_backend.common.service.demo.DemoDataLoader when
-- app.demo.enabled=true, inside a single transaction guarded by the demo_data_marker table.
-- Assumes the base seed already exists (users, products with phases and recipes, packagings,
-- sectors, quality parameters, materials); every reference is looked up by name, never by id.
--
-- What it creates (deterministic thanks to setseed):
--   * 72 production orders spread evenly over the last 365 days plus 2 PENDIENTE orders created today.
--   * Mostly APROBADA orders whose batch is COMPLETADO with every phase COMPLETADA.
--   * 6 RECHAZADA orders (batch CANCELADO and inactive, phases SUSPENDIDA, reserve returned).
--   * 5 batches CANCELADO because a phase was RECHAZADA by quality (critical parameter failed).
--   * The most recent batches EN_PRODUCCION: earlier phases COMPLETADA, one EN_PROCESO or
--     BAJO_REVISION, the rest PENDIENTE.
--   * production_materials per phase from the recipes, quality results (a few failed and
--     re-measured as a new version), and the RESERVA / EGRESO / DEVUELTO / INGRESO movements the
--     application itself records for each of those events.
--
-- Values follow the application rules:
--   * standard_input / standard_output = product phase input / output * (order quantity / standard quantity).
--   * product_waste = what ProductionPhase#calculateProductWaste (@PreUpdate) computes.
--   * movement_waste = liquid lost when transferring the previous phase output to this phase input.
--   * Order quantity = whole packages * packaging size; final_quantity = floor(last output / packaging size).
--   * Only the 2 PENDIENTE orders change material stock (stock -> reserved_stock, as the app does).
--     Historical movements net to zero on the current stock: each executed order gets a completed
--     INGRESO purchase (two days earlier) equal to what it consumed (EGRESO minus the INGRESO that a
--     cancellation returned); RESERVA + EGRESO/DEVUELTO net to zero on reserved_stock.

DO $$
DECLARE
    n_orders CONSTANT INTEGER := 72;
    rejected_orders CONSTANT INTEGER[] := ARRAY[5, 17, 31, 46, 58, 69];
    v_now TIMESTAMPTZ := now();

    u_creator BIGINT;
    u_approver BIGINT;
    u_quality BIGINT;
    u_fallback BIGINT;

    product_ids BIGINT[];
    n_products INTEGER;

    i INTEGER;
    v_is_pending BOOLEAN;
    v_is_rejected_order BOOLEAN;
    v_reject_pos INTEGER;
    v_state TEXT;
    v_review_used BOOLEAN := false;

    v_product_id BIGINT;
    v_std_qty NUMERIC;
    v_unit VARCHAR;
    v_pkg_id BIGINT;
    v_pkg_qty NUMERIC;
    v_requested NUMERIC;
    v_batch_qty INTEGER;
    v_order_qty NUMERIC;
    v_mult NUMERIC;
    v_order_eff NUMERIC;

    v_created TIMESTAMPTZ;
    v_validated TIMESTAMPTZ;
    v_planned TIMESTAMPTZ;
    v_t TIMESTAMPTZ;
    v_est_hours NUMERIC;
    v_last_end TIMESTAMPTZ;
    v_cancel_time TIMESTAMPTZ;
    v_last_output NUMERIC;
    n_phases INTEGER;

    v_batch_id BIGINT;
    v_order_id BIGINT;

    ph RECORD;
    q RECORD;
    pm RECORD;
    pos INTEGER;
    v_phase_id BIGINT;
    v_sector BIGINT;
    v_status TEXT;
    v_std_in NUMERIC;
    v_std_out NUMERIC;
    v_in NUMERIC;
    v_out NUMERIC;
    v_prev_out NUMERIC;
    v_pwaste NUMERIC;
    v_mwaste NUMERIC;
    v_eff NUMERIC;
    v_p_start TIMESTAMPTZ;
    v_p_end TIMESTAMPTZ;
    v_fail_param BIGINT;
    v_adjust_param BIGINT;
BEGIN
    PERFORM setseed(0.373);

    -- Reference data (by name, like the sample-production-order-*.sql scripts)
    SELECT id INTO u_fallback FROM users ORDER BY id LIMIT 1;
    SELECT COALESCE((SELECT id FROM users WHERE username = 'supervisorproduccion'), u_fallback) INTO u_creator;
    SELECT COALESCE((SELECT id FROM users WHERE username = 'gerenteplanta'), u_fallback) INTO u_approver;
    SELECT COALESCE((SELECT id FROM users WHERE username = 'supervisorcalidad'), u_fallback) INTO u_quality;

    SELECT array_agg(id ORDER BY id) INTO product_ids
    FROM products
    WHERE is_active = true AND is_ready = true;
    n_products := COALESCE(array_length(product_ids, 1), 0);

    IF u_fallback IS NULL OR n_products = 0 THEN
        RAISE EXCEPTION 'Demo dataset needs the base seed (users and ready products) to exist';
    END IF;

    -- Measured values per quality parameter: valid range and a value that fails the parameter
    CREATE TEMP TABLE demo_quality_values (
        name VARCHAR(20) PRIMARY KEY,
        lo NUMERIC,
        hi NUMERIC,
        decimals INTEGER,
        unit TEXT,
        good_text TEXT,
        bad_text TEXT
    ) ON COMMIT DROP;

    INSERT INTO demo_quality_values (name, lo, hi, decimals, unit, good_text, bad_text) VALUES
        ('Granulometria', 320, 380, 0, 'μm', NULL, '560 μm'),
        ('Humedad Malta', 4.0, 5.2, 1, '%', NULL, '6.4 %'),
        ('Temp Macerac', 65, 67.5, 1, '°C', NULL, '58 °C'),
        ('pH Macerac', 5.2, 5.5, 2, 'pH', NULL, '5.92 pH'),
        ('Claridad', 9, 22, 0, 'NTU', NULL, '58 NTU'),
        ('Temp Filtrado', 76, 79.5, 1, '°C', NULL, '68 °C'),
        ('Plato Final', 12.0, 13.2, 1, '°P', NULL, '9.6 °P'),
        ('Tiempo Lupulo', 9, 13, 0, 'min', NULL, '4 min'),
        ('Temp Ferm', 18, 20.5, 1, '°C', NULL, '25.5 °C'),
        ('Densidad Ferm', 1.008, 1.013, 3, 'SG', NULL, '1.024 SG'),
        ('Alcohol Final', 0.2, 0.45, 2, '% ABV', NULL, '0.72 % ABV'),
        ('Temp Columna', 62, 66, 1, '°C', NULL, '78 °C'),
        ('Diacetilo', 0.05, 0.10, 2, 'ppm', NULL, '0.19 ppm'),
        ('Turbidez', 3, 7, 1, 'EBC', NULL, '24 EBC'),
        ('CO2 Volumen', 2.3, 2.6, 1, 'vol CO2', NULL, '1.6 vol CO2'),
        ('Presion Tank', 16, 20, 0, 'psi', NULL, '27 psi'),
        ('Sellado', NULL, NULL, NULL, NULL, 'Hermético', 'Fuga en tapa'),
        ('Etiquetado', NULL, NULL, NULL, NULL, 'OK', 'Desalineada');

    FOR i IN 0 .. n_orders + 1 LOOP
        v_is_pending := i >= n_orders;
        v_is_rejected_order := i = ANY (rejected_orders);

        -- Product mix: ~45% first product, ~30% second, ~25% third (wraps if there are fewer)
        v_product_id := product_ids[1 + (CASE WHEN i % 20 < 9 THEN 0 WHEN i % 20 < 15 THEN 1 ELSE 2 END) % n_products];
        SELECT standard_quantity, unit_measurement INTO v_std_qty, v_unit FROM products WHERE id = v_product_id;

        -- Packaging: 70% the smallest compatible one (bottle), 30% the largest (barrel)
        IF i % 10 < 7 THEN
            SELECT id, quantity INTO v_pkg_id, v_pkg_qty FROM packagings
            WHERE is_active = true AND unit_measurement = v_unit ORDER BY quantity ASC, id LIMIT 1;
        ELSE
            SELECT id, quantity INTO v_pkg_id, v_pkg_qty FROM packagings
            WHERE is_active = true AND unit_measurement = v_unit ORDER BY quantity DESC, id LIMIT 1;
        END IF;
        CONTINUE WHEN v_pkg_id IS NULL OR v_std_qty IS NULL OR v_std_qty = 0;

        -- Dates: evenly spread over the last 365 days, office hours (UTC-3)
        IF v_is_pending THEN
            v_created := v_now - make_interval(hours => CASE WHEN i = n_orders THEN 20 ELSE 3 END);
            v_validated := NULL;
            v_planned := date_trunc('day', v_now) + make_interval(days => 1 + (i - n_orders), hours => 11);
        ELSE
            v_created := date_trunc('day', v_now - interval '365 days' + make_interval(secs => i * 365.0 / n_orders * 86400))
                         + make_interval(hours => 12 + (i % 7), mins => (i * 17) % 60);
            v_validated := v_created + make_interval(hours => 1 + (i % 4), mins => (i * 13) % 60);
            v_planned := LEAST(date_trunc('day', v_validated) + make_interval(days => 1 + (i % 3), hours => 11),
                               v_now - interval '6 hours');
        END IF;

        -- Quantity: varied sizes, more volume in summer (Dec-Feb), less in winter (Jun-Aug)
        v_requested := (ARRAY[600, 800, 1000, 1000, 1200, 1500, 2000])[1 + (i * 3) % 7]
                       * CASE WHEN EXTRACT(MONTH FROM v_created) IN (12, 1, 2) THEN 1.25
                              WHEN EXTRACT(MONTH FROM v_created) IN (6, 7, 8) THEN 0.8
                              ELSE 1.0 END;
        v_batch_qty := floor(v_requested / v_pkg_qty)::INTEGER;
        v_order_qty := round(v_batch_qty * v_pkg_qty, 3);
        v_mult := round(v_order_qty / v_std_qty, 6);

        -- Pending orders reserve stock now: skip them if the stock is not enough (the app would refuse)
        IF v_is_pending AND EXISTS (
            SELECT 1 FROM recipes r
            JOIN product_phases pp ON pp.id = r.id_product_phase
            JOIN materials m ON m.id = r.id_material
            WHERE pp.id_product = v_product_id AND m.stock < round(r.quantity::NUMERIC * v_mult, 6)
        ) THEN
            CONTINUE;
        END IF;

        SELECT count(*), COALESCE(sum(estimated_hours), 0) INTO n_phases, v_est_hours
        FROM product_phases WHERE id_product = v_product_id;

        -- Per-order efficiency: oscillates through the year, with an occasional bad batch
        v_order_eff := 0.972 + 0.012 * sin(i / 4.0) - CASE WHEN random()::NUMERIC < 0.08 THEN 0.035 ELSE 0 END;

        v_reject_pos := CASE i WHEN 9 THEN 4 WHEN 24 THEN 6 WHEN 38 THEN 2 WHEN 52 THEN 5 WHEN 63 THEN 6 ELSE 0 END;
        IF v_reject_pos > n_phases THEN
            v_reject_pos := n_phases;
        END IF;

        INSERT INTO batches (id, code, id_packaging, status, quantity, creation_date, planned_date,
                             start_date, completed_date, estimated_completed_date, assigned_user_id, is_active)
        VALUES (nextval('batches_seq'), NULL, v_pkg_id, 'PENDIENTE', v_batch_qty, v_created, v_planned,
                NULL, NULL, v_planned + make_interval(secs => v_est_hours * 3600), u_creator, true)
        RETURNING id INTO v_batch_id;
        UPDATE batches SET code = 'LOT-' || v_batch_id WHERE id = v_batch_id;

        INSERT INTO production_orders (id, id_batch, id_product, status, quantity, creation_date,
                                       validation_date, created_by_user_id, approved_by_user_id)
        VALUES (nextval('production_orders_seq'), v_batch_id, v_product_id,
                CASE WHEN v_is_pending THEN 'PENDIENTE' WHEN v_is_rejected_order THEN 'RECHAZADA' ELSE 'APROBADA' END,
                v_order_qty, v_created, v_validated, u_creator,
                CASE WHEN v_is_pending OR v_is_rejected_order THEN NULL ELSE u_approver END)
        RETURNING id INTO v_order_id;

        v_state := 'running';
        v_t := v_planned;
        v_prev_out := NULL;
        v_last_output := NULL;
        v_last_end := NULL;
        v_cancel_time := NULL;
        pos := 0;

        FOR ph IN
            SELECT id, phase, phase_order, input, output, output_unit, COALESCE(estimated_hours, 1) AS estimated_hours
            FROM product_phases
            WHERE id_product = v_product_id
            ORDER BY phase_order
        LOOP
            pos := pos + 1;
            v_std_in := round(ph.input::NUMERIC * v_mult, 2);
            v_std_out := round(ph.output::NUMERIC * v_mult, 2);
            v_in := NULL;
            v_out := NULL;
            v_pwaste := NULL;
            v_mwaste := NULL;
            v_p_start := NULL;
            v_p_end := NULL;
            v_sector := NULL;

            IF v_is_pending THEN
                v_status := 'PENDIENTE';
            ELSIF v_is_rejected_order OR v_state = 'cancelled' THEN
                v_status := 'SUSPENDIDA';
            ELSIF v_state = 'current' THEN
                v_status := 'PENDIENTE';
            ELSE
                v_p_start := v_t;
                v_p_end := v_t + make_interval(secs => ph.estimated_hours * 3600 * (0.9 + random()::NUMERIC * 0.3));
                SELECT id INTO v_sector FROM sectors
                WHERE is_active = true AND phase = ph.phase ORDER BY id LIMIT 1;

                -- Measured input/output
                v_eff := LEAST(1.0, v_order_eff + (random()::NUMERIC - 0.5) * 0.012);
                IF pos = 1 THEN
                    v_in := 0;
                    v_mwaste := 0;
                    v_out := round(v_std_out * v_eff, 2);
                ELSE
                    v_in := CASE WHEN random()::NUMERIC < 0.18 THEN round(v_prev_out * (0.985 + random()::NUMERIC * 0.012), 2)
                                 ELSE v_prev_out END;
                    v_mwaste := round(v_prev_out - v_in, 2);
                    v_out := round(v_in * (ph.output::NUMERIC / COALESCE(NULLIF(ph.input::NUMERIC, 0), ph.output::NUMERIC)) * v_eff, 2);
                END IF;

                -- product_waste exactly as ProductionPhase#calculateProductWaste
                IF v_std_in = 0 THEN
                    v_pwaste := 0;
                ELSIF v_in < v_std_in AND v_out = v_in THEN
                    v_pwaste := 0;
                ELSE
                    v_pwaste := round(GREATEST(v_std_out * (v_in / v_std_in) - v_out, 0), 3);
                END IF;

                IF v_p_end > v_now THEN
                    -- Phase still running: the batch is in production
                    v_state := 'current';
                    v_p_end := NULL;
                    IF NOT v_review_used AND v_p_start < v_now - interval '2 hours' THEN
                        -- One phase waiting for the supervisor's review, measurements already recorded
                        v_review_used := true;
                        v_status := 'BAJO_REVISION';
                    ELSE
                        v_status := 'EN_PROCESO';
                        v_in := NULL;
                        v_out := NULL;
                        v_pwaste := NULL;
                        v_mwaste := NULL;
                    END IF;
                ELSIF pos = v_reject_pos THEN
                    v_status := 'RECHAZADA';
                    v_state := 'cancelled';
                    v_cancel_time := v_p_end;
                ELSE
                    v_status := 'COMPLETADA';
                    v_prev_out := v_out;
                    v_last_output := v_out;
                    v_last_end := v_p_end;
                    v_t := v_p_end + make_interval(mins => (random()::NUMERIC * 40)::INTEGER);
                END IF;
            END IF;

            INSERT INTO production_phases (id, id_batch, id_sector, phase, phase_order, status, input, output,
                                           standard_input, standard_output, output_unit, product_waste,
                                           movement_waste, start_date, end_date)
            VALUES (nextval('production_phases_seq'), v_batch_id, v_sector, ph.phase, ph.phase_order, v_status,
                    v_in, v_out, v_std_in, v_std_out, ph.output_unit, v_pwaste, v_mwaste, v_p_start, v_p_end)
            RETURNING id INTO v_phase_id;

            -- Materials of the phase, created with the order (as reserveMaterials does)
            INSERT INTO production_materials (id, id_material, id_production_phase, quantity, creation_date)
            SELECT nextval('production_materials_seq'), r.id_material, v_phase_id,
                   round(r.quantity::NUMERIC * v_mult, 6), v_created
            FROM recipes r
            WHERE r.id_product_phase = ph.id
            ORDER BY r.id;

            -- Quality results for measured phases
            IF v_status IN ('COMPLETADA', 'RECHAZADA', 'BAJO_REVISION') THEN
                v_fail_param := NULL;
                v_adjust_param := NULL;
                IF v_status = 'RECHAZADA' THEN
                    SELECT id INTO v_fail_param FROM quality_parameters
                    WHERE is_active = true AND phase = ph.phase ORDER BY is_critical DESC, id LIMIT 1;
                ELSIF v_status = 'COMPLETADA' AND random()::NUMERIC < 0.08 THEN
                    SELECT id INTO v_adjust_param FROM quality_parameters
                    WHERE is_active = true AND phase = ph.phase AND is_critical = false ORDER BY id LIMIT 1;
                END IF;

                FOR q IN
                    SELECT qp.id,
                           COALESCE(v.good_text,
                                    round(v.lo + random()::NUMERIC * (v.hi - v.lo), v.decimals)::TEXT || ' ' || v.unit,
                                    'OK') AS good_value,
                           COALESCE(v.bad_text, 'Fuera de rango') AS bad_value
                    FROM quality_parameters qp
                    LEFT JOIN demo_quality_values v ON v.name = qp.name
                    WHERE qp.is_active = true AND qp.phase = ph.phase
                    ORDER BY qp.id
                LOOP
                    IF v_adjust_param IS NOT NULL THEN
                        -- Non-critical deviation: first measurement kept as history, phase adjusted and re-measured
                        INSERT INTO production_phases_qualities (id, id_production_phase, id_quality_parameter, value,
                                                                 is_approved, is_active, version, realization_date)
                        VALUES (nextval('production_phases_qualities_seq'), v_phase_id, q.id,
                                CASE WHEN q.id = v_adjust_param THEN q.bad_value ELSE q.good_value END,
                                q.id <> v_adjust_param, false, 1,
                                COALESCE(v_p_end, v_now) - interval '3 hours');
                        INSERT INTO production_phases_qualities (id, id_production_phase, id_quality_parameter, value,
                                                                 is_approved, is_active, version, realization_date)
                        VALUES (nextval('production_phases_qualities_seq'), v_phase_id, q.id, q.good_value,
                                true, true, 2, COALESCE(v_p_end, v_now) - interval '30 minutes');
                    ELSE
                        INSERT INTO production_phases_qualities (id, id_production_phase, id_quality_parameter, value,
                                                                 is_approved, is_active, version, realization_date)
                        VALUES (nextval('production_phases_qualities_seq'), v_phase_id, q.id,
                                CASE WHEN q.id = v_fail_param THEN q.bad_value ELSE q.good_value END,
                                q.id IS DISTINCT FROM v_fail_param, true, 1,
                                COALESCE(v_p_end, v_now - interval '1 hour') - interval '30 minutes');
                    END IF;
                END LOOP;
            END IF;
        END LOOP;

        -- Final batch state
        IF v_is_pending THEN
            NULL; -- stays PENDIENTE until the scheduler starts it on its planned date
        ELSIF v_is_rejected_order THEN
            UPDATE batches SET status = 'CANCELADO', is_active = false WHERE id = v_batch_id;
        ELSIF v_state = 'cancelled' THEN
            UPDATE batches SET status = 'CANCELADO', start_date = v_planned, completed_date = v_cancel_time
            WHERE id = v_batch_id;
        ELSIF v_state = 'current' THEN
            UPDATE batches SET status = 'EN_PRODUCCION', start_date = v_planned WHERE id = v_batch_id;
        ELSE
            UPDATE batches SET status = 'COMPLETADO', start_date = v_planned, completed_date = v_last_end,
                               final_quantity = floor(v_last_output / v_pkg_qty)::INTEGER
            WHERE id = v_batch_id;
        END IF;

        -- Purchase that covered what this order finally consumed (EGRESO minus what a cancellation returned),
        -- recorded two days before the order so the history nets to zero on the current stock
        IF NOT v_is_pending AND NOT v_is_rejected_order THEN
            INSERT INTO movements (id, id_material, type, status, stock, reason, location, creation_date,
                                   realization_date, created_by_user_id, completed_by_user_id)
            SELECT nextval('movements_seq'), c.id_material, 'INGRESO', 'COMPLETADO', c.qty,
                   'Compra a proveedor', 'Almacen de materias primas', v_created - interval '2 days',
                   v_created - interval '2 days' + interval '4 hours',
                   (SELECT id FROM users WHERE username = 'supervisoralmacen'),
                   (SELECT id FROM users WHERE username = 'operarioalmacen')
            FROM (
                SELECT pmat.id_material,
                       sum(CASE WHEN v_state = 'cancelled' AND pp.status = 'SUSPENDIDA' THEN 0
                                ELSE round(pmat.quantity::NUMERIC, 2) END) AS qty
                FROM production_materials pmat
                JOIN production_phases pp ON pp.id = pmat.id_production_phase
                WHERE pp.id_batch = v_batch_id
                GROUP BY pmat.id_material
            ) c
            WHERE c.qty > 0
            ORDER BY c.id_material;
        END IF;

        -- Movements the application records: RESERVA on creation, then EGRESO (approved) or DEVUELTO (rejected)
        INSERT INTO movements (id, id_material, type, status, stock, reason, creation_date, realization_date)
        SELECT nextval('movements_seq'), pmat.id_material, 'RESERVA', 'COMPLETADO', round(pmat.quantity::NUMERIC, 2),
               'El stock se fue :RESERVA', v_created, v_created
        FROM production_materials pmat
        JOIN production_phases pp ON pp.id = pmat.id_production_phase
        WHERE pp.id_batch = v_batch_id
        ORDER BY pmat.id;

        IF v_is_pending THEN
            -- Reserve stock now, as MovementServiceImpl#createReserveOrReturn does
            FOR pm IN
                SELECT pmat.id_material, pmat.quantity
                FROM production_materials pmat
                JOIN production_phases pp ON pp.id = pmat.id_production_phase
                WHERE pp.id_batch = v_batch_id
                ORDER BY pmat.id
            LOOP
                UPDATE materials
                SET reserved_stock = round((COALESCE(reserved_stock, 0) + pm.quantity)::NUMERIC, 2),
                    stock = round((stock - pm.quantity)::NUMERIC, 2)
                WHERE id = pm.id_material;
            END LOOP;
        ELSIF v_is_rejected_order THEN
            INSERT INTO movements (id, id_material, type, status, stock, reason, creation_date, realization_date)
            SELECT nextval('movements_seq'), pmat.id_material, 'DEVUELTO', 'COMPLETADO', round(pmat.quantity::NUMERIC, 2),
                   'El stock se fue :DEVUELTO', v_validated, v_validated
            FROM production_materials pmat
            JOIN production_phases pp ON pp.id = pmat.id_production_phase
            WHERE pp.id_batch = v_batch_id
            ORDER BY pmat.id;
        ELSE
            INSERT INTO movements (id, id_material, type, status, stock, reason, creation_date, realization_date)
            SELECT nextval('movements_seq'), pmat.id_material, 'EGRESO', 'COMPLETADO', round(pmat.quantity::NUMERIC, 2),
                   'El stock salio de reserva ', v_validated, v_validated
            FROM production_materials pmat
            JOIN production_phases pp ON pp.id = pmat.id_production_phase
            WHERE pp.id_batch = v_batch_id
            ORDER BY pmat.id;
        END IF;

        IF v_state = 'cancelled' THEN
            -- Cancelled batch: materials of the suspended phases go back to the warehouse (INGRESO, done by an operator)
            INSERT INTO movements (id, id_material, type, status, stock, reason, location, creation_date,
                                   realization_date, created_by_user_id, completed_by_user_id)
            SELECT nextval('movements_seq'), pmat.id_material, 'INGRESO', 'COMPLETADO', round(pmat.quantity::NUMERIC, 2),
                   'Cancelación de lote, material devuelto', 'Almacen de materias primas', v_cancel_time,
                   v_cancel_time + interval '3 hours', u_quality,
                   (SELECT id FROM users WHERE username = 'operarioalmacen')
            FROM production_materials pmat
            JOIN production_phases pp ON pp.id = pmat.id_production_phase
            WHERE pp.id_batch = v_batch_id AND pp.status = 'SUSPENDIDA'
            ORDER BY pmat.id;
        END IF;
    END LOOP;

    PERFORM setval('batches_seq', COALESCE((SELECT MAX(id) FROM batches), 1), true);
    PERFORM setval('production_orders_seq', COALESCE((SELECT MAX(id) FROM production_orders), 1), true);
    PERFORM setval('production_phases_seq', COALESCE((SELECT MAX(id) FROM production_phases), 1), true);
    PERFORM setval('production_phases_qualities_seq', COALESCE((SELECT MAX(id) FROM production_phases_qualities), 1), true);
    PERFORM setval('production_materials_seq', COALESCE((SELECT MAX(id) FROM production_materials), 1), true);
    PERFORM setval('movements_seq', COALESCE((SELECT MAX(id) FROM movements), 1), true);
END $$;
