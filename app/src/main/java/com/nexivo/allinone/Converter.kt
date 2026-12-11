package com.nexivo.allinone

/** One unit. value in base units = (value + offset) * factor. */
class UnitDef(val name: String, val symbol: String, val factor: Double, val offset: Double = 0.0)

class UnitCategory(val name: String, val units: List<UnitDef>)

object Converter {

    val categories: List<UnitCategory> = listOf(
        UnitCategory(
            "Length", listOf(
                UnitDef("Millimetre", "mm", 0.001),
                UnitDef("Centimetre", "cm", 0.01),
                UnitDef("Metre", "m", 1.0),
                UnitDef("Kilometre", "km", 1000.0),
                UnitDef("Inch", "in", 0.0254),
                UnitDef("Foot", "ft", 0.3048),
                UnitDef("Yard", "yd", 0.9144),
                UnitDef("Mile", "mi", 1609.344)
            )
        ),
        UnitCategory(
            "Mass", listOf(
                UnitDef("Milligram", "mg", 0.000001),
                UnitDef("Gram", "g", 0.001),
                UnitDef("Kilogram", "kg", 1.0),
                UnitDef("Quintal", "q", 100.0),
                UnitDef("Tonne", "t", 1000.0),
                UnitDef("Ounce", "oz", 0.028349523125),
                UnitDef("Pound", "lb", 0.45359237)
            )
        ),
        UnitCategory(
            "Temperature", listOf(
                UnitDef("Celsius", "°C", 1.0, 273.15),
                UnitDef("Fahrenheit", "°F", 5.0 / 9.0, 459.67),
                UnitDef("Kelvin", "K", 1.0, 0.0)
            )
        ),
        UnitCategory(
            "Area", listOf(
                UnitDef("Square cm", "cm²", 0.0001),
                UnitDef("Square metre", "m²", 1.0),
                UnitDef("Square km", "km²", 1000000.0),
                UnitDef("Hectare", "ha", 10000.0),
                UnitDef("Acre", "ac", 4046.8564224),
                UnitDef("Square foot", "ft²", 0.09290304)
            )
        ),
        UnitCategory(
            "Volume", listOf(
                UnitDef("Millilitre", "mL", 0.001),
                UnitDef("Litre", "L", 1.0),
                UnitDef("Cubic metre", "m³", 1000.0),
                UnitDef("Teaspoon", "tsp", 0.00492892159375),
                UnitDef("Tablespoon", "tbsp", 0.01478676478125),
                UnitDef("Cup", "cup", 0.2365882365),
                UnitDef("Gallon (US)", "gal", 3.785411784)
            )
        ),
        UnitCategory(
            "Speed", listOf(
                UnitDef("Metre/second", "m/s", 1.0),
                UnitDef("Kilometre/hour", "km/h", 1.0 / 3.6),
                UnitDef("Mile/hour", "mph", 0.44704),
                UnitDef("Knot", "kn", 0.514444444444)
            )
        ),
        UnitCategory(
            "Time", listOf(
                UnitDef("Millisecond", "ms", 0.001),
                UnitDef("Second", "s", 1.0),
                UnitDef("Minute", "min", 60.0),
                UnitDef("Hour", "h", 3600.0),
                UnitDef("Day", "day", 86400.0),
                UnitDef("Week", "wk", 604800.0)
            )
        ),
        UnitCategory(
            "File size", listOf(
                UnitDef("Byte", "B", 1.0),
                UnitDef("Kilobyte", "KB", 1024.0),
                UnitDef("Megabyte", "MB", 1048576.0),
                UnitDef("Gigabyte", "GB", 1073741824.0),
                UnitDef("Terabyte", "TB", 1099511627776.0)
            )
        )
    )

    fun convert(value: Double, from: UnitDef, to: UnitDef): Double {
        val base = (value + from.offset) * from.factor
        return base / to.factor - to.offset
    }
}
