package app.calorietraining

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp

@DrawableRes
internal fun workoutExerciseIconResource(name: String): Int? =
    photoForExercise(name)?.let { workoutGuideIcons[it.name] }

@Composable
internal fun WorkoutExerciseIcon(name: String, modifier: Modifier = Modifier) {
    val size = modifier.size(40.dp)
    val description = name.ifBlank { "Упражнение" }
    val tint = MaterialTheme.colorScheme.onSurface
    val resource = workoutExerciseIconResource(name)
    if (resource != null) {
        Icon(painterResource(resource), description, size, tint)
    } else {
        Box(
            size.clearAndSetSemantics {
                contentDescription = description
                role = Role.Image
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.firstOrNull(Char::isLetter)?.uppercase() ?: "?",
                style = MaterialTheme.typography.titleMedium,
                color = tint,
            )
        }
    }
}

private val workoutGuideIcons = mapOf(
    "Тяга вертикального блока" to R.drawable.wg_wide_grip_lat_pulldown,
    "Жим штанги лёжа" to R.drawable.wg_bench_press,
    "Жим гантелей лёжа" to R.drawable.wg_dumbbell_bench_press,
    "Жим гантелей на наклонной скамье" to R.drawable.wg_incline_dumbbell_press,
    "Тяга горизонтального блока" to R.drawable.wg_seated_row,
    "Тяга гантели одной рукой" to R.drawable.wg_one_arm_dumbbell_row,
    "Подтягивания" to R.drawable.wg_pull_up,
    "Становая тяга" to R.drawable.wg_deadlift,
    "Приседания со штангой" to R.drawable.wg_squat,
    "Жим ногами" to R.drawable.wg_leg_press,
    "Разгибание ног сидя" to R.drawable.wg_leg_extension,
    "Сгибание ног лёжа" to R.drawable.wg_lying_leg_curl,
    "Жим гантелей сидя" to R.drawable.wg_seated_dumbbell_press,
    "Подъём гантелей в стороны" to R.drawable.wg_lateral_raise,
    "Сгибание рук молотком" to R.drawable.wg_hammer_curl,
    "Разгибание рук на блоке с канатом" to R.drawable.wg_rope_tricep_pushdown,
    "Сведение рук в кроссовере" to R.drawable.wg_cable_fly,
    "Жим штанги на наклонной скамье" to R.drawable.wg_incline_bench_press,
    "Разводка гантелей лёжа" to R.drawable.wg_dumbbell_fly,
    "Отжимания на брусьях на грудь" to R.drawable.wg_chest_dip,
    "Отжимания от пола" to R.drawable.wg_push_up,
    "Жим в тренажёре сидя" to R.drawable.wg_machine_chest_press,
    "Тяга штанги в наклоне" to R.drawable.wg_barbell_row,
    "Т-тяга" to R.drawable.wg_t_bar_row,
    "Тяга верхнего блока узким хватом" to R.drawable.wg_close_grip_lat_pulldown,
    "Гиперэкстензия" to R.drawable.wg_back_extension,
    "Пуловер на блоке прямыми руками" to R.drawable.wg_straight_arm_pulldown,
    "Шраги с гантелями" to R.drawable.wg_dumbbell_shrug,
    "Румынская тяга" to R.drawable.wg_romanian_deadlift,
    "Выпады с гантелями" to R.drawable.wg_walking_lunge,
    "Болгарские сплит-приседания" to R.drawable.wg_bulgarian_split_squat,
    "Подъём на носки стоя" to R.drawable.wg_standing_calf_raise,
    "Подъём на носки сидя" to R.drawable.wg_seated_calf_raise,
    "Ягодичный мост со штангой" to R.drawable.wg_hip_thrust,
    "Гоблет-присед" to R.drawable.wg_goblet_squat,
    "Гакк-присед" to R.drawable.wg_hack_squat,
    "Сведение ног в тренажёре" to R.drawable.wg_hip_adduction_machine,
    "Разведение ног в тренажёре" to R.drawable.wg_hip_abduction_machine,
    "Приседания в Смите" to R.drawable.wg_smith_machine_squat,
    "Армейский жим стоя" to R.drawable.wg_overhead_press,
    "Разведение гантелей в наклоне" to R.drawable.wg_rear_delt_fly,
    "Подъём гантелей перед собой" to R.drawable.wg_front_raise,
    "Тяга штанги к подбородку" to R.drawable.wg_upright_row,
    "Тяга каната к лицу" to R.drawable.wg_face_pull,
    "Подъём штанги на бицепс" to R.drawable.wg_bicep_curl,
    "Подъём гантелей на бицепс поочерёдно" to R.drawable.wg_bicep_curl,
    "Сгибание рук на нижнем блоке" to R.drawable.wg_cable_curl,
    "Сгибание рук на скамье Скотта" to R.drawable.wg_preacher_curl,
    "Разгибание рук на блоке с V-рукоятью" to R.drawable.wg_tricep_pushdown,
    "Разгибание из-за головы на блоке с канатом" to R.drawable.wg_overhead_tricep_extension,
    "Французский жим EZ-штангой" to R.drawable.wg_skull_crusher,
    "Жим штанги узким хватом" to R.drawable.wg_close_grip_bench_press,
    "Отжимания на брусьях на трицепс" to R.drawable.wg_dip,
    "Скручивания" to R.drawable.wg_crunch,
    "Подъём ног в висе" to R.drawable.wg_hanging_leg_raise,
    "Планка" to R.drawable.wg_plank,
    "Скручивания на блоке" to R.drawable.wg_cable_crunch,
    "Жим гантелей на скамье с наклоном вниз" to R.drawable.wg_decline_dumbbell_press,
    "Разводка гантелей на наклонной скамье" to R.drawable.wg_incline_cable_fly,
    "Сведение рук в тренажёре" to R.drawable.wg_pec_deck,
    "Подтягивания обратным хватом" to R.drawable.wg_chin_up,
    "Тяга в тренажёре с упором грудью" to R.drawable.wg_chest_supported_row,
    "Тяга нижнего блока одной рукой" to R.drawable.wg_single_arm_cable_row,
    "Шраги со штангой" to R.drawable.wg_shrug,
    "Наклоны со штангой на плечах" to R.drawable.wg_good_morning,
    "Фронтальные приседания" to R.drawable.wg_front_squat,
    "Зашагивания на скамью с гантелями" to R.drawable.wg_step_up,
    "Сгибание ног сидя" to R.drawable.wg_seated_leg_curl,
    "Становая тяга сумо" to R.drawable.wg_sumo_deadlift,
    "Выпады со штангой" to R.drawable.wg_reverse_lunge,
    "Жим Арнольда" to R.drawable.wg_arnold_press,
    "Подъём руки в сторону на блоке" to R.drawable.wg_cable_lateral_raise,
    "Жим в тренажёре на плечи" to R.drawable.wg_machine_shoulder_press,
    "Обратные разведения в тренажёре" to R.drawable.wg_reverse_pec_deck,
    "Подъём EZ-штанги на бицепс" to R.drawable.wg_ez_bar_curl,
    "Концентрированный подъём на бицепс" to R.drawable.wg_concentration_curl,
    "Разгибание руки с гантелью в наклоне" to R.drawable.wg_tricep_kickback,
    "Сгибание запястий со штангой" to R.drawable.wg_wrist_curl,
    "Русские скручивания" to R.drawable.wg_russian_twist,
    "Подъём ног лёжа" to R.drawable.wg_lying_leg_raise,
    "Отведение ноги назад в кроссовере" to R.drawable.wg_cable_kickback,
)
