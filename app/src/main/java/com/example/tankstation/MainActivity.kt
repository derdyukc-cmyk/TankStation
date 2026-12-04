<?xml version="1.0" encoding="utf-8"?>
<ScrollView xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:fillViewport="true"
    android:background="#000000">

    <LinearLayout
        android:orientation="vertical"
        android:padding="10dp"
        android:layout_width="match_parent"
        android:layout_height="wrap_content">

        <!-- Шапка -->
        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:gravity="center_vertical">

            <TextView android:id="@+id/tvConn"
                android:layout_width="0dp" android:layout_weight="1"
                android:layout_height="wrap_content"
                android:text="Не подключено" android:textColor="#9E9E9E" android:textSize="14sp"/>

            <Button android:id="@+id/btnConnect"
                android:layout_width="wrap_content" android:layout_height="wrap_content"
                android:backgroundTint="#26C6DA" android:textColor="#000000"
                android:text="Подключить" android:textSize="14sp"/>
        </LinearLayout>

        <TextView android:id="@+id/tvError"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:textColor="#FF1744" android:textSize="12sp"/>

        <!-- ===== Зеркало экрана станции ===== -->
        <TextView android:id="@+id/tvState"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_marginTop="8dp"
            android:text="Режим: —" android:textColor="#FFFFFF"
            android:textSize="26sp" android:textStyle="bold"/>

        <LinearLayout android:orientation="horizontal" android:layout_marginTop="4dp"
            android:layout_width="match_parent" android:layout_height="wrap_content">

            <LinearLayout android:orientation="vertical" android:layout_weight="1"
                android:layout_width="0dp" android:layout_height="wrap_content">
                <TextView android:id="@+id/tvCur"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="Тек. доза: 0.00 л" android:textColor="#FFFFFF" android:textSize="16sp"/>
                <TextView android:id="@+id/tvDose"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="Посл. доза: 0.00 л" android:textColor="#FFFFFF" android:textSize="16sp"/>
                <TextView android:id="@+id/tvTotal"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="Сумма: 0.00 л" android:textColor="#FFFFFF" android:textSize="16sp"/>
            </LinearLayout>

            <LinearLayout android:orientation="vertical" android:layout_weight="1"
                android:layout_width="0dp" android:layout_height="wrap_content">
                <TextView android:id="@+id/tvD1"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="ДУТ1: —" android:textColor="#FFFFFF" android:textSize="16sp"/>
                <TextView android:id="@+id/tvD2"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="ДУТ2: —" android:textColor="#FFFFFF" android:textSize="16sp"/>
                <TextView android:id="@+id/tvTblCount"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:text="Точек: 0" android:textColor="#9E9E9E" android:textSize="16sp"/>
            </LinearLayout>
        </LinearLayout>

        <TextView android:id="@+id/tvVol"
            android:layout_width="wrap_content" android:layout_height="wrap_content"
            android:layout_marginTop="4dp"
            android:text="V = —" android:textColor="#00FFFF"
            android:textSize="22sp" android:textStyle="bold"/>

        <!-- ===== Пульт ===== -->
        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_marginTop="12dp">

            <Button android:id="@+id/btnStop"
                android:layout_width="0dp" android:layout_weight="2"
                android:layout_height="58dp"
                android:backgroundTint="#B71C1C" android:textColor="#FFFFFF"
                android:textStyle="bold" android:textSize="20sp" android:text="СТОП"/>

            <Button android:id="@+id/btnUp"
                android:layout_width="0dp" android:layout_weight="1"
                android:layout_height="58dp" android:layout_marginStart="6dp"
                android:backgroundTint="#0E3A3A" android:textColor="#00FFFF"
                android:textStyle="bold" android:textSize="26sp" android:text="→"/>
        </LinearLayout>

        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_marginTop="6dp">

            <View android:layout_width="0dp" android:layout_weight="1"
                android:layout_height="1dp"/>

            <Button android:id="@+id/btnMode"
                android:layout_width="0dp" android:layout_weight="2"
                android:layout_height="48dp"
                android:backgroundTint="#1565C0" android:textColor="#FFFFFF"
                android:textStyle="bold" android:textSize="18sp" android:text="МОДА"/>

            <View android:layout_width="0dp" android:layout_weight="1"
                android:layout_height="1dp"/>
        </LinearLayout>

        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_marginTop="6dp">

            <Button android:id="@+id/btnDown"
                android:layout_width="0dp" android:layout_weight="1"
                android:layout_height="58dp" android:layout_marginEnd="6dp"
                android:backgroundTint="#0E3A3A" android:textColor="#00FFFF"
                android:textStyle="bold" android:textSize="26sp" android:text="←"/>

            <Button android:id="@+id/btnStart"
                android:layout_width="0dp" android:layout_weight="2"
                android:layout_height="58dp"
                android:backgroundTint="#1B5E20" android:textColor="#FFFFFF"
                android:textStyle="bold" android:textSize="20sp" android:text="СТАРТ"/>
        </LinearLayout>

        <!-- Доза и пауза -->
        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_marginTop="12dp">
            <EditText android:id="@+id/etDose" android:layout_width="0dp"
                android:layout_weight="1" android:layout_height="wrap_content"
                android:inputType="numberDecimal" android:hint="Доза, л"/>
            <Button android:id="@+id/btnSetDose" android:layout_width="wrap_content"
                android:layout_height="wrap_content" android:text="Задать"/>
        </LinearLayout>

        <LinearLayout android:orientation="horizontal"
            android:layout_width="match_parent" android:layout_height="wrap_content">
            <EditText android:id="@+id/etPause" android:layout_width="0dp"
                android:layout_weight="1" android:layout_height="wrap_content"
                android:inputType="numberDecimal" android:hint="Пауза, с"/>
            <Button android:id="@+id/btnSetPause" android:layout_width="wrap_content"
                android:layout_height="wrap_content" android:text="Задать"/>
        </LinearLayout>

        <!-- Служебные -->
        <Button android:id="@+id/btnSendTable" android:layout_width="match_parent"
            android:layout_height="wrap_content" android:text="Выгрузить таблицу (BT)"/>
        <Button android:id="@+id/btnExportCsv" android:layout_width="match_parent"
            android:layout_height="wrap_content" android:text="Экспорт таблицы в CSV"/>
        <Button android:id="@+id/btnWipe" android:layout_width="match_parent"
            android:layout_height="wrap_content" android:text="Очистить таблицу"/>
        <Button android:id="@+id/btnLog" android:layout_width="match_parent"
            android:layout_height="wrap_content" android:text="Лог"/>

        <TextView android:id="@+id/tvLog"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:visibility="gone"
            android:background="#101014" android:padding="6dp"
            android:fontFamily="monospace" android:textColor="#9E9E9E" android:textSize="11sp"/>

        <TextView android:layout_width="match_parent" android:layout_height="wrap_content"
            android:textStyle="bold" android:paddingTop="12dp" android:textColor="#FFFFFF"
            android:text="Таблицы тарировки"/>

        <ScrollView android:id="@+id/scrollTable"
            android:layout_width="match_parent" android:layout_height="260dp"
            android:background="#101014" android:padding="6dp">
            <LinearLayout android:orientation="vertical"
                android:layout_width="match_parent" android:layout_height="wrap_content">
                <TextView android:id="@+id/tvTable1"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:fontFamily="monospace" android:textColor="#00FFFF" android:textSize="12sp"/>
                <TextView android:id="@+id/tvTable2"
                    android:layout_width="match_parent" android:layout_height="wrap_content"
                    android:fontFamily="monospace" android:textColor="#FFEB3B" android:textSize="12sp"/>
            </LinearLayout>
        </ScrollView>

    </LinearLayout>
</ScrollView>
